package dev.arthur.pitwall.api;

import java.time.Instant;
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
			.param("until", until.atOffset(java.time.ZoneOffset.UTC))
			.query((rs, i) -> new LapInfo(rs.getInt("lap_number"),
					rs.getObject("completed_at", java.time.OffsetDateTime.class).toInstant(), rs.getDouble("lap_duration"),
					rs.getBoolean("pit_out"), rs.getObject("stint_number", Integer.class), rs.getString("compound")))
			.list();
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
