package dev.arthur.pitwall.ingestion;

import static dev.arthur.pitwall.ingestion.SqlTime.toInstant;
import static dev.arthur.pitwall.ingestion.SqlTime.toSql;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import dev.arthur.pitwall.ingestion.openf1.GapValue;
import dev.arthur.pitwall.ingestion.openf1.OpenF1CarData;
import dev.arthur.pitwall.ingestion.openf1.OpenF1Driver;
import dev.arthur.pitwall.ingestion.openf1.OpenF1Interval;
import dev.arthur.pitwall.ingestion.openf1.OpenF1Lap;
import dev.arthur.pitwall.ingestion.openf1.OpenF1Location;
import dev.arthur.pitwall.ingestion.openf1.OpenF1Pit;
import dev.arthur.pitwall.ingestion.openf1.OpenF1Position;
import dev.arthur.pitwall.ingestion.openf1.OpenF1RaceControl;
import dev.arthur.pitwall.ingestion.openf1.OpenF1Session;
import dev.arthur.pitwall.ingestion.openf1.OpenF1Stint;
import dev.arthur.pitwall.ingestion.openf1.OpenF1Weather;

/**
 * Grava os dados brutos da OpenF1.
 *
 * <p>Toda inserção usa {@code ON CONFLICT DO NOTHING} sobre a chave natural da tabela: importar a
 * mesma janela duas vezes não duplica nada. É isso que torna seguro repetir uma etapa ao retomar um job.
 * As inserções vão em lotes ({@code batchUpdate}); com {@code reWriteBatchedInserts=true} na URL do
 * banco, o driver junta cada lote num único INSERT com várias linhas.
 */
@Repository
public class IngestionRepository {

	private final JdbcTemplate jdbc;

	private final int batchSize;

	public IngestionRepository(JdbcTemplate jdbc, IngestionProperties properties) {
		this.jdbc = jdbc;
		this.batchSize = properties.batchSize();
	}

	public record SessionRange(Instant start, Instant end) {
	}

	/**
	 * Metadados da sessão podem ser corrigidos pela OpenF1, por isso aqui é upsert, não DO NOTHING.
	 */
	public void upsertSession(OpenF1Session s) {
		jdbc.update("""
				INSERT INTO sessions (session_key, meeting_key, year, circuit, session_type, date_start, date_end)
				VALUES (?, ?, ?, ?, ?, ?, ?)
				ON CONFLICT (session_key) DO UPDATE SET
				  meeting_key = EXCLUDED.meeting_key, year = EXCLUDED.year, circuit = EXCLUDED.circuit,
				  session_type = EXCLUDED.session_type, date_start = EXCLUDED.date_start, date_end = EXCLUDED.date_end
				""", s.sessionKey(), s.meetingKey(), s.year(), s.circuitShortName(), s.sessionName(),
				toSql(s.dateStart()), toSql(s.dateEnd()));
	}

	public Optional<SessionRange> findSessionRange(int sessionKey) {
		return jdbc.query("SELECT date_start, date_end FROM sessions WHERE session_key = ?",
				(rs, row) -> new SessionRange(toInstant(rs, "date_start"), toInstant(rs, "date_end")), sessionKey)
			.stream()
			.findFirst();
	}

	public void markSessionImported(int sessionKey) {
		jdbc.update("UPDATE sessions SET imported_at = now() WHERE session_key = ?", sessionKey);
	}

	public void insertDrivers(List<OpenF1Driver> rows) {
		batch("""
				INSERT INTO drivers (session_key, driver_number, name_acronym, full_name, team_name, team_colour)
				VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING
				""", rows, d -> new Object[] { d.sessionKey(), d.driverNumber(), d.nameAcronym(), d.fullName(),
				d.teamName(), d.teamColour() });
	}

	public void insertLaps(List<OpenF1Lap> rows) {
		batch("""
				INSERT INTO laps (session_key, driver_number, lap_number, date_start, lap_duration,
				                  sector1, sector2, sector3, is_pit_out_lap)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING
				""", rows, l -> new Object[] { l.sessionKey(), l.driverNumber(), l.lapNumber(), toSql(l.dateStart()),
				l.lapDuration(), l.sector1(), l.sector2(), l.sector3(), l.pitOutLap() });
	}

	public void insertStints(List<OpenF1Stint> rows) {
		batch("""
				INSERT INTO stints (session_key, driver_number, stint_number, compound, lap_start, lap_end,
				                    tyre_age_at_start)
				VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING
				""", rows, s -> new Object[] { s.sessionKey(), s.driverNumber(), s.stintNumber(), s.compound(),
				s.lapStart(), s.lapEnd(), s.tyreAgeAtStart() });
	}

	public void insertPitStops(List<OpenF1Pit> rows) {
		batch("""
				INSERT INTO pit_stops (session_key, driver_number, lap_number, ts, pit_duration, stop_duration)
				VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING
				""", rows.stream().filter(p -> p.date() != null).toList(), p -> new Object[] { p.sessionKey(),
				p.driverNumber(), p.lapNumber(), toSql(p.date()), p.pitDuration(), p.stopDuration() });
	}

	public void insertRaceControl(List<OpenF1RaceControl> rows) {
		batch("""
				INSERT INTO race_control (ts, session_key, category, flag, scope, sector, lap_number,
				                          driver_number, message)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING
				""", rows.stream().filter(r -> r.date() != null && r.message() != null).toList(),
				r -> new Object[] { toSql(r.date()), r.sessionKey(), r.category(), r.flag(), r.scope(), r.sector(),
						r.lapNumber(), r.driverNumber(), r.message() });
	}

	public void insertWeather(List<OpenF1Weather> rows) {
		batch("""
				INSERT INTO weather (ts, session_key, air_temperature, track_temperature, humidity, pressure,
				                     rainfall, wind_speed, wind_direction)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING
				""", rows.stream().filter(w -> w.date() != null).toList(),
				w -> new Object[] { toSql(w.date()), w.sessionKey(), w.airTemperature(), w.trackTemperature(),
						w.humidity(), w.pressure(), w.rainfall() == null ? null : w.rainfall() != 0, w.windSpeed(),
						w.windDirection() });
	}

	public void insertPositions(List<OpenF1Position> rows) {
		batch("""
				INSERT INTO positions (ts, session_key, driver_number, position)
				VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING
				""", rows.stream().filter(p -> p.date() != null && p.position() != null).toList(),
				p -> new Object[] { toSql(p.date()), p.sessionKey(), p.driverNumber(), p.position() });
	}

	public void insertIntervals(List<OpenF1Interval> rows) {
		batch("""
				INSERT INTO intervals (ts, session_key, driver_number, gap_to_leader, interval_ahead, laps_down)
				VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING
				""", rows.stream().filter(i -> i.date() != null).toList(), i -> {
			GapValue gap = GapValue.parse(i.gapToLeader());
			GapValue ahead = GapValue.parse(i.interval());
			return new Object[] { toSql(i.date()), i.sessionKey(), i.driverNumber(), gap.seconds(), ahead.seconds(),
					gap.lapsDown() };
		});
	}

	public void insertLocations(List<OpenF1Location> rows) {
		batch("""
				INSERT INTO car_location (ts, session_key, driver_number, x, y, z)
				VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING
				""", rows.stream().filter(l -> l.date() != null).toList(),
				l -> new Object[] { toSql(l.date()), l.sessionKey(), l.driverNumber(), l.x(), l.y(), l.z() });
	}

	public void insertCarData(List<OpenF1CarData> rows) {
		batch("""
				INSERT INTO car_data (ts, session_key, driver_number, speed, rpm, n_gear, throttle, brake, drs)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING
				""", rows.stream().filter(c -> c.date() != null).toList(),
				c -> new Object[] { toSql(c.date()), c.sessionKey(), c.driverNumber(), c.speed(), c.rpm(), c.nGear(),
						c.throttle(), c.brake(), c.drs() });
	}

	private <T> void batch(String sql, List<T> rows, Function<T, Object[]> toArgs) {
		for (int from = 0; from < rows.size(); from += batchSize) {
			List<Object[]> args = rows.subList(from, Math.min(from + batchSize, rows.size()))
				.stream()
				.map(toArgs)
				.map(Objects::requireNonNull)
				.toList();
			jdbc.batchUpdate(sql, args);
		}
	}

}
