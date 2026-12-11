package dev.arthur.pitwall.replay;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Lê os dados importados como uma única sequência cronológica de eventos.
 *
 * <p>Cada parte do {@code UNION ALL} transforma uma tabela num tipo de evento e já monta o payload em
 * JSON no próprio banco. A ordem é total e determinística ({@code ts}, tipo, piloto): rodar o mesmo
 * trecho duas vezes produz exatamente a mesma sequência.
 *
 * <p>O intervalo é semiaberto à esquerda, {@code (from, to]}: o fim de uma janela é o começo exclusivo
 * da próxima, então nenhum evento é publicado duas vezes nem pulado.
 *
 * <p>Fora por enquanto: {@code car_data}, que entra junto com a telemetria do piloto em foco.
 */
@Repository
public class ReplayEventRepository {

	private static final String LOCATION_SQL = """
			  UNION ALL
			  SELECT ts, 'LOCATION', 3, driver_number,
			         json_build_object('x', x, 'y', y, 'z', z)::text
			    FROM car_location
			   WHERE session_key = :sk AND ts > :from AND ts <= :to
			""";

	private static final String EVENTS_SQL_TEMPLATE = """
			SELECT ts, type, driver_number, payload FROM (
			  SELECT ts, 'POSITION' AS type, 1 AS ord, driver_number,
			         json_build_object('position', position)::text AS payload
			    FROM positions
			   WHERE session_key = :sk AND ts > :from AND ts <= :to
			  UNION ALL
			  SELECT ts, 'INTERVAL', 2, driver_number,
			         json_build_object('gapToLeader', gap_to_leader, 'interval', interval_ahead, 'lapsDown', laps_down)::text
			    FROM intervals
			   WHERE session_key = :sk AND ts > :from AND ts <= :to
			%s
			  UNION ALL
			  SELECT completed_at, 'LAP_COMPLETED', 4, driver_number,
			         json_build_object('lapNumber', lap_number, 'lapDuration', lap_duration, 'sector1', sector1,
			                           'sector2', sector2, 'sector3', sector3, 'isPitOutLap', is_pit_out_lap)::text
			    FROM (SELECT *, date_start + make_interval(secs => lap_duration::float8) AS completed_at
			            FROM laps
			           WHERE session_key = :sk AND lap_duration IS NOT NULL) l
			   WHERE completed_at > :from AND completed_at <= :to
			  UNION ALL
			  SELECT l.date_start, 'STINT_STARTED', 5, s.driver_number,
			         json_build_object('stintNumber', s.stint_number, 'compound', s.compound, 'lapStart', s.lap_start,
			                           'tyreAgeAtStart', s.tyre_age_at_start)::text
			    FROM stints s
			    JOIN laps l ON l.session_key = s.session_key AND l.driver_number = s.driver_number
			               AND l.lap_number = s.lap_start
			   WHERE s.session_key = :sk AND l.date_start > :from AND l.date_start <= :to
			  UNION ALL
			  SELECT ts, 'PIT_STOP', 6, driver_number,
			         json_build_object('lapNumber', lap_number, 'pitDuration', pit_duration, 'stopDuration', stop_duration)::text
			    FROM pit_stops
			   WHERE session_key = :sk AND ts > :from AND ts <= :to
			  UNION ALL
			  SELECT ts, 'RACE_CONTROL', 7, driver_number,
			         json_build_object('category', category, 'flag', flag, 'scope', scope, 'sector', sector,
			                           'lapNumber', lap_number, 'message', message)::text
			    FROM race_control
			   WHERE session_key = :sk AND ts > :from AND ts <= :to
			  UNION ALL
			  SELECT ts, 'WEATHER', 8, NULL::int,
			         json_build_object('airTemperature', air_temperature, 'trackTemperature', track_temperature,
			                           'humidity', humidity, 'pressure', pressure, 'rainfall', rainfall,
			                           'windSpeed', wind_speed, 'windDirection', wind_direction)::text
			    FROM weather
			   WHERE session_key = :sk AND ts > :from AND ts <= :to
			) e
			ORDER BY ts, ord, driver_number NULLS FIRST
			""";

	private static final String EVENTS_SQL = EVENTS_SQL_TEMPLATE.formatted(LOCATION_SQL);

	/** Os mesmos eventos sem as posições no mapa (~80% das linhas), para reconstruir o estado no SEEK. */
	private static final String STATE_EVENTS_SQL = EVENTS_SQL_TEMPLATE.formatted("");

	/**
	 * Último valor conhecido de cada piloto até {@code at}: posição, intervalo e clima. Exemplo: o grid
	 * de largada é registrado cerca de uma hora antes da corrida, fora da janela do replay.
	 */
	private static final String BASELINE_SQL = """
			SELECT ts, type, driver_number, payload FROM (
			  (SELECT DISTINCT ON (driver_number) ts, 'POSITION' AS type, 1 AS ord, driver_number,
			          json_build_object('position', position)::text AS payload
			     FROM positions
			    WHERE session_key = :sk AND ts <= :at
			    ORDER BY driver_number, ts DESC)
			  UNION ALL
			  (SELECT DISTINCT ON (driver_number) ts, 'INTERVAL', 2, driver_number,
			          json_build_object('gapToLeader', gap_to_leader, 'interval', interval_ahead, 'lapsDown', laps_down)::text
			     FROM intervals
			    WHERE session_key = :sk AND ts <= :at
			    ORDER BY driver_number, ts DESC)
			  UNION ALL
			  (SELECT ts, 'WEATHER', 8, NULL::int,
			          json_build_object('airTemperature', air_temperature, 'trackTemperature', track_temperature,
			                            'humidity', humidity, 'pressure', pressure, 'rainfall', rainfall,
			                            'windSpeed', wind_speed, 'windDirection', wind_direction)::text
			     FROM weather
			    WHERE session_key = :sk AND ts <= :at
			    ORDER BY ts DESC LIMIT 1)
			) e
			ORDER BY ts, ord, driver_number NULLS FIRST
			""";

	public record ReplaySession(int sessionKey, Instant dateStart, Instant dateEnd, boolean imported) {
	}

	private final JdbcClient jdbc;

	public ReplayEventRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public Optional<ReplaySession> findSession(int sessionKey) {
		return jdbc.sql("SELECT session_key, date_start, date_end, imported_at IS NOT NULL AS imported FROM sessions WHERE session_key = ?")
			.param(sessionKey)
			.query((rs, row) -> new ReplaySession(rs.getInt("session_key"), instant(rs, "date_start"),
					instant(rs, "date_end"), rs.getBoolean("imported")))
			.optional();
	}

	public List<ReplayEvent> findBetween(int sessionKey, long epoch, Instant from, Instant to) {
		return find(EVENTS_SQL, sessionKey, epoch, from, to);
	}

	/** Como {@link #findBetween}, sem as posições no mapa. */
	public List<ReplayEvent> findStateEventsBetween(int sessionKey, long epoch, Instant from, Instant to) {
		return find(STATE_EVENTS_SQL, sessionKey, epoch, from, to);
	}

	/**
	 * Alvo do SEEK por volta: o instante em que o líder completa a volta {@code lap - 1} (o mesmo
	 * {@code ts} do evento {@code LAP_COMPLETED}, que entra porque o intervalo é fechado à direita). O
	 * {@code date_start} da volta seguinte não serve: na OpenF1 ele vem alguns décimos antes do fim
	 * calculado da anterior, e o líder apareceria uma volta atrás. Volta 1 = largada.
	 */
	public Optional<Instant> findLapStart(int sessionKey, int lap) {
		String sql = lap <= 1 ? """
				SELECT date_start AS start FROM laps
				 WHERE session_key = ? AND lap_number = ? AND date_start IS NOT NULL
				 ORDER BY date_start LIMIT 1
				""" : """
				SELECT date_start + make_interval(secs => lap_duration::float8) AS start FROM laps
				 WHERE session_key = ? AND lap_number = ? - 1 AND date_start IS NOT NULL AND lap_duration IS NOT NULL
				 ORDER BY start LIMIT 1
				""";
		return jdbc.sql(sql).params(sessionKey, Math.max(lap, 1)).query((rs, row) -> instant(rs, "start")).optional();
	}

	private List<ReplayEvent> find(String sql, int sessionKey, long epoch, Instant from, Instant to) {
		return jdbc.sql(sql)
			.param("sk", sessionKey)
			.param("from", from.atOffset(ZoneOffset.UTC))
			.param("to", to.atOffset(ZoneOffset.UTC))
			.query((rs, row) -> new ReplayEvent(ReplayEvent.VERSION, epoch, rs.getString("type"), sessionKey,
					(Integer) rs.getObject("driver_number"), instant(rs, "ts"), rs.getString("payload")))
			.list();
	}

	/**
	 * Estado de partida em {@code at}, publicado antes dos eventos da janela: sem ele, a classificação
	 * ficaria vazia até a primeira ultrapassagem. Também é a base do SEEK.
	 */
	public List<ReplayEvent> findBaseline(int sessionKey, long epoch, Instant at) {
		return jdbc.sql(BASELINE_SQL)
			.param("sk", sessionKey)
			.param("at", at.atOffset(ZoneOffset.UTC))
			.query((rs, row) -> new ReplayEvent(ReplayEvent.VERSION, epoch, rs.getString("type"), sessionKey,
					(Integer) rs.getObject("driver_number"), instant(rs, "ts"), rs.getString("payload")))
			.list();
	}

	private static Instant instant(ResultSet rs, String column) throws SQLException {
		OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
		return value == null ? null : value.toInstant();
	}

}
