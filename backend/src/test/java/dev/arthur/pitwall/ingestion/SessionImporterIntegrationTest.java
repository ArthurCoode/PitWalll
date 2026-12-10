package dev.arthur.pitwall.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import dev.arthur.pitwall.IntegrationTest;

/**
 * Critérios de pronto do importador, num TimescaleDB real: importar de novo não duplica nada, e um
 * import que cai no meio continua de onde parou.
 */
@IntegrationTest
class SessionImporterIntegrationTest {

	private static final List<String> TABLES = List.of("drivers", "laps", "stints", "pit_stops", "race_control",
			"weather", "positions", "intervals", "car_location", "car_data");

	@Autowired
	SessionImporter importer;

	@Autowired
	ImportJobRepository jobs;

	@Autowired
	IngestionRepository data;

	@Autowired
	FakeOpenF1Api api;

	@Autowired
	JdbcClient jdbc;

	@Test
	void importsEverythingAndReimportingDoesNotDuplicateRows() {
		int sessionKey = 1001;
		prepareSession(sessionKey);

		ImportJob first = jobs.create(sessionKey);
		importer.run(first);
		Map<String, Long> afterFirst = countRows(sessionKey);

		assertThat(jobs.findById(first.id()).orElseThrow().status()).isEqualTo(ImportStatus.DONE);
		assertThat(afterFirst).containsEntry("drivers", 3L)
			.containsEntry("laps", 9L)
			.containsEntry("pit_stops", 1L)
			.containsEntry("race_control", 2L)
			.containsEntry("car_location", FakeOpenF1Api.ROWS_PER_WINDOWED_ENDPOINT)
			.containsEntry("car_data", FakeOpenF1Api.ROWS_PER_WINDOWED_ENDPOINT)
			.containsEntry("intervals", FakeOpenF1Api.ROWS_PER_WINDOWED_ENDPOINT);
		assertThat(importedAt(sessionKey)).isNotNull();

		ImportJob second = jobs.create(sessionKey);
		importer.run(second);

		assertThat(jobs.findById(second.id()).orElseThrow().status()).isEqualTo(ImportStatus.DONE);
		assertThat(countRows(sessionKey)).isEqualTo(afterFirst);
	}

	@Test
	void lappedDriverIsStoredAsLapsDownInsteadOfSeconds() {
		int sessionKey = 1003;
		prepareSession(sessionKey);
		importer.run(jobs.create(sessionKey));

		Map<String, Object> row = jdbc.sql("""
				SELECT gap_to_leader, laps_down FROM intervals
				WHERE session_key = ? AND driver_number = 16 LIMIT 1
				""").param(sessionKey).query().singleRow();

		assertThat(row.get("gap_to_leader")).isNull();
		assertThat(row.get("laps_down")).isEqualTo(1);
	}

	@Test
	void resumesFromTheWindowWhereItStopped() {
		int sessionKey = 1002;
		prepareSession(sessionKey);
		Instant thirdWindow = FakeOpenF1Api.RANGE_START.plus(Duration.ofMinutes(30));
		api.failOnce("location", sessionKey, thirdWindow);

		ImportJob job = jobs.create(sessionKey);
		importer.run(job);

		ImportJob failed = jobs.findById(job.id()).orElseThrow();
		assertThat(failed.status()).isEqualTo(ImportStatus.FAILED);
		assertThat(failed.step()).isEqualTo(ImportStep.LOCATION);
		assertThat(failed.cursor()).isEqualTo(thirdWindow);
		assertThat(failed.error()).contains("Falha simulada");

		api.clearCalls();
		jobs.requeue(job.id());
		importer.run(jobs.findById(job.id()).orElseThrow());

		assertThat(jobs.findById(job.id()).orElseThrow().status()).isEqualTo(ImportStatus.DONE);
		assertThat(countRows(sessionKey)).containsEntry("car_location", FakeOpenF1Api.ROWS_PER_WINDOWED_ENDPOINT)
			.containsEntry("car_data", FakeOpenF1Api.ROWS_PER_WINDOWED_ENDPOINT);

		List<String> callsAfterResume = api.calls(sessionKey);
		assertThat(callsAfterResume.getFirst()).isEqualTo("location@" + thirdWindow);
		assertThat(callsAfterResume).noneMatch(call -> call.startsWith("drivers") || call.startsWith("intervals"));
	}

	private void prepareSession(int sessionKey) {
		data.upsertSession(api.session(sessionKey).orElseThrow());
	}

	private Map<String, Long> countRows(int sessionKey) {
		Map<String, Long> counts = new LinkedHashMap<>();
		for (String table : TABLES) {
			counts.put(table, jdbc.sql("SELECT count(*) FROM " + table + " WHERE session_key = ?")
				.param(sessionKey)
				.query(Long.class)
				.single());
		}
		return counts;
	}

	private Object importedAt(int sessionKey) {
		return jdbc.sql("SELECT imported_at FROM sessions WHERE session_key = ?")
			.param(sessionKey)
			.query()
			.singleValue();
	}

}
