package dev.arthur.pitwall.api;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Consultas de leitura para a tela de seleção e para o painel. */
@Repository
class SessionCatalog {

	record SessionSummary(int sessionKey, int meetingKey, int year, String circuit, String sessionType,
			Instant dateStart, boolean imported, Integer totalLaps) {
	}

	record DriverInfo(int driverNumber, String acronym, String fullName, String teamName, String teamColour) {
	}

	record TrackPoint(int x, int y) {
	}

	/** Contorno da pista: as posições de um carro ao longo de uma volta limpa. */
	record Track(int sessionKey, int driverNumber, int lapNumber, List<TrackPoint> points) {
	}

	record LapInfo(int lapNumber, Instant completedAt, double seconds, boolean pitOutLap, Integer stint,
			String compound) {
	}

	/** Uma amostra de telemetria; {@code t} em segundos desde o início da volta. */
	record CarSample(double t, Integer speed, Integer rpm, Integer gear, Integer throttle, Integer brake,
			Integer drs) {
	}

	record LocationSample(double t, int x, int y) {
	}

	/** Telemetria de uma volta completa: canais do carro, posições e parciais. */
	record LapTelemetry(int driverNumber, int lapNumber, double seconds, Double sector1, Double sector2,
			Double sector3, boolean pitOutLap, String compound, Integer tyreAge, List<CarSample> samples,
			List<LocationSample> locations) {
	}

	/** Um stint até onde a corrida já chegou: {@code lapEnd} nunca passa da última volta completada. */
	record StintBar(int driverNumber, int stint, String compound, int lapStart, int lapEnd, Integer tyreAgeAtStart) {
	}

	private final JdbcClient jdbc;

	SessionCatalog(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	List<SessionSummary> sessions() {
		return jdbc.sql("""
				SELECT s.session_key, s.meeting_key, s.year, s.circuit, s.session_type, s.date_start,
				       s.imported_at IS NOT NULL AS imported,
				       (SELECT max(l.lap_number) FROM laps l WHERE l.session_key = s.session_key) AS total_laps
				FROM sessions s
				ORDER BY s.date_start DESC
				""")
			.query((rs, i) -> new SessionSummary(rs.getInt("session_key"), rs.getInt("meeting_key"),
					rs.getInt("year"), rs.getString("circuit"), rs.getString("session_type"),
					rs.getTimestamp("date_start").toInstant(), rs.getBoolean("imported"),
					rs.getObject("total_laps", Integer.class)))
			.list();
	}

	boolean exists(int sessionKey) {
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM sessions WHERE session_key = ?)")
			.param(sessionKey)
			.query(Boolean.class)
			.single();
	}

	/**
	 * A volta de referência é a mais rápida da corrida (fora a volta 1 e as de saída dos boxes): a
	 * mais rápida nunca é sob safety car nem tem pit stop, então o traçado é o da pista. Pontos em
	 * (0, 0) são falhas de leitura da OpenF1 e ficam de fora.
	 */
	Optional<Track> track(int sessionKey) {
		record Row(int driverNumber, int lapNumber, int x, int y) {
		}
		List<Row> rows = jdbc.sql("""
				WITH ref AS (
				  SELECT driver_number, lap_number, date_start,
				         date_start + make_interval(secs => lap_duration::float8) AS date_end
				    FROM laps
				   WHERE session_key = :sk AND lap_number > 1 AND lap_duration IS NOT NULL
				     AND date_start IS NOT NULL AND NOT coalesce(is_pit_out_lap, false)
				   ORDER BY lap_duration
				   LIMIT 1
				)
				SELECT r.driver_number, r.lap_number, c.x, c.y
				  FROM ref r
				  JOIN car_location c ON c.session_key = :sk AND c.driver_number = r.driver_number
				                     AND c.ts >= r.date_start AND c.ts <= r.date_end
				 WHERE NOT (c.x = 0 AND c.y = 0)
				 ORDER BY c.ts
				""")
			.param("sk", sessionKey)
			.query((rs, i) -> new Row(rs.getInt("driver_number"), rs.getInt("lap_number"), rs.getInt("x"),
					rs.getInt("y")))
			.list();
		if (rows.isEmpty()) {
			return Optional.empty();
		}
		return Optional.of(new Track(sessionKey, rows.getFirst().driverNumber(), rows.getFirst().lapNumber(),
				rows.stream().map(r -> new TrackPoint(r.x(), r.y())).toList()));
	}

	/**
	 * Voltas completadas de um piloto até {@code until} (tempo virtual da sala), com o stint de cada
	 * uma. O corte no servidor evita entregar o resto da corrida antes da hora.
	 */
	List<LapInfo> laps(int sessionKey, int driverNumber, Instant until) {
		return jdbc.sql("""
				SELECT l.lap_number, l.completed_at, l.lap_duration, coalesce(l.is_pit_out_lap, false) AS pit_out,
				       s.stint_number, s.compound
				  FROM (SELECT *, date_start + make_interval(secs => lap_duration::float8) AS completed_at
				          FROM laps
				         WHERE session_key = :sk AND driver_number = :n AND lap_duration IS NOT NULL
				           AND date_start IS NOT NULL) l
				  LEFT JOIN stints s ON s.session_key = l.session_key AND s.driver_number = l.driver_number
				                    AND l.lap_number BETWEEN s.lap_start AND coalesce(s.lap_end, l.lap_number)
				 WHERE l.completed_at <= :until
				 ORDER BY l.lap_number
				""")
			.param("sk", sessionKey)
			.param("n", driverNumber)
			.param("until", until.atOffset(ZoneOffset.UTC))
			.query((rs, i) -> new LapInfo(rs.getInt("lap_number"),
					rs.getObject("completed_at", OffsetDateTime.class).toInstant(), rs.getDouble("lap_duration"),
					rs.getBoolean("pit_out"), rs.getObject("stint_number", Integer.class), rs.getString("compound")))
			.list();
	}

	/**
	 * Telemetria de uma volta, se ela já foi completada até {@code until}. A janela da volta vai de
	 * {@code date_start} até {@code date_start + lap_duration}; amostras de posição em (0, 0) são falhas
	 * de leitura e ficam de fora.
	 */
	Optional<LapTelemetry> telemetry(int sessionKey, int driverNumber, int lapNumber, Instant until) {
		record Lap(OffsetDateTime start, OffsetDateTime end, double seconds, Double s1, Double s2, Double s3,
				boolean pitOut, String compound, Integer tyreAge) {
		}
		Optional<Lap> found = jdbc.sql("""
				SELECT l.date_start, l.date_start + make_interval(secs => l.lap_duration::float8) AS date_end,
				       l.lap_duration, l.sector1, l.sector2, l.sector3, coalesce(l.is_pit_out_lap, false) AS pit_out,
				       s.compound, s.tyre_age_at_start + (l.lap_number - s.lap_start) AS tyre_age
				  FROM laps l
				  LEFT JOIN stints s ON s.session_key = l.session_key AND s.driver_number = l.driver_number
				                    AND l.lap_number BETWEEN s.lap_start AND coalesce(s.lap_end, l.lap_number)
				 WHERE l.session_key = :sk AND l.driver_number = :n AND l.lap_number = :lap
				   AND l.lap_duration IS NOT NULL AND l.date_start IS NOT NULL
				   AND l.date_start + make_interval(secs => l.lap_duration::float8) <= :until
				""")
			.param("sk", sessionKey)
			.param("n", driverNumber)
			.param("lap", lapNumber)
			.param("until", until.atOffset(ZoneOffset.UTC))
			.query((rs, i) -> new Lap(rs.getObject("date_start", OffsetDateTime.class),
					rs.getObject("date_end", OffsetDateTime.class), rs.getDouble("lap_duration"),
					decimal(rs.getBigDecimal("sector1")), decimal(rs.getBigDecimal("sector2")),
					decimal(rs.getBigDecimal("sector3")), rs.getBoolean("pit_out"), rs.getString("compound"),
					rs.getObject("tyre_age", Integer.class)))
			.optional();
		if (found.isEmpty()) {
			return Optional.empty();
		}
		Lap lap = found.get();
		long startMicros = micros(lap.start());
		List<CarSample> samples = jdbc.sql("""
				SELECT ts, speed, rpm, n_gear, throttle, brake, drs FROM car_data
				 WHERE session_key = :sk AND driver_number = :n AND ts >= :from AND ts <= :to
				 ORDER BY ts
				""")
			.param("sk", sessionKey)
			.param("n", driverNumber)
			.param("from", lap.start())
			.param("to", lap.end())
			.query((rs, i) -> new CarSample(seconds(rs.getObject("ts", OffsetDateTime.class), startMicros),
					rs.getObject("speed", Integer.class), rs.getObject("rpm", Integer.class),
					rs.getObject("n_gear", Integer.class), rs.getObject("throttle", Integer.class),
					rs.getObject("brake", Integer.class), rs.getObject("drs", Integer.class)))
			.list();
		List<LocationSample> locations = jdbc.sql("""
				SELECT ts, x, y FROM car_location
				 WHERE session_key = :sk AND driver_number = :n AND ts >= :from AND ts <= :to
				   AND NOT (x = 0 AND y = 0)
				 ORDER BY ts
				""")
			.param("sk", sessionKey)
			.param("n", driverNumber)
			.param("from", lap.start())
			.param("to", lap.end())
			.query((rs, i) -> new LocationSample(seconds(rs.getObject("ts", OffsetDateTime.class), startMicros),
					rs.getInt("x"), rs.getInt("y")))
			.list();
		return Optional.of(new LapTelemetry(driverNumber, lapNumber, lap.seconds(), lap.s1(), lap.s2(), lap.s3(),
				lap.pitOut(), lap.compound(), lap.tyreAge(), samples, locations));
	}

	/**
	 * Stints de todos os pilotos até {@code until}. Cada stint é cortado na última volta que o piloto já
	 * completou, e os que ainda não começaram ficam de fora: a troca de pneu só aparece depois de
	 * acontecer.
	 */
	List<StintBar> strategy(int sessionKey, Instant until) {
		return jdbc.sql("""
				WITH done AS (
				  SELECT driver_number, max(lap_number) AS laps
				    FROM laps
				   WHERE session_key = :sk AND date_start IS NOT NULL AND lap_duration IS NOT NULL
				     AND date_start + make_interval(secs => lap_duration::float8) <= :until
				   GROUP BY driver_number
				)
				SELECT s.driver_number, s.stint_number, s.compound, s.lap_start,
				       least(coalesce(s.lap_end, d.laps), d.laps) AS lap_end, s.tyre_age_at_start
				  FROM stints s
				  JOIN done d ON d.driver_number = s.driver_number
				 WHERE s.session_key = :sk AND s.lap_start <= d.laps
				 ORDER BY s.driver_number, s.stint_number
				""")
			.param("sk", sessionKey)
			.param("until", until.atOffset(ZoneOffset.UTC))
			.query((rs, i) -> new StintBar(rs.getInt("driver_number"), rs.getInt("stint_number"),
					rs.getString("compound"), rs.getInt("lap_start"), rs.getInt("lap_end"),
					rs.getObject("tyre_age_at_start", Integer.class)))
			.list();
	}

	private static Double decimal(java.math.BigDecimal value) {
		return value == null ? null : value.doubleValue();
	}

	private static long micros(OffsetDateTime t) {
		Instant i = t.toInstant();
		return i.getEpochSecond() * 1_000_000 + i.getNano() / 1_000;
	}

	/** Segundos desde o início da volta, com precisão de milissegundo. */
	private static double seconds(OffsetDateTime t, long startMicros) {
		return Math.round((micros(t) - startMicros) / 1_000.0) / 1_000.0;
	}

	List<DriverInfo> drivers(int sessionKey) {
		return jdbc.sql("""
				SELECT driver_number, name_acronym, full_name, team_name, team_colour
				FROM drivers WHERE session_key = ? ORDER BY driver_number
				""")
			.param(sessionKey)
			.query((rs, i) -> new DriverInfo(rs.getInt("driver_number"), rs.getString("name_acronym"),
					rs.getString("full_name"), rs.getString("team_name"), rs.getString("team_colour")))
			.list();
	}

}
