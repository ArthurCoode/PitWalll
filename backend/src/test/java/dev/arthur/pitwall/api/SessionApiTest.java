package dev.arthur.pitwall.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.RestClient;

import dev.arthur.pitwall.IntegrationTest;
import dev.arthur.pitwall.ingestion.FakeOpenF1Api;
import dev.arthur.pitwall.ingestion.ImportJobRepository;
import dev.arthur.pitwall.ingestion.IngestionRepository;
import dev.arthur.pitwall.ingestion.SessionImporter;

@IntegrationTest
class SessionApiTest {

	private static final int SESSION = 4004;

	@Value("${local.server.port}")
	int port;

	@Autowired
	SessionImporter importer;

	@Autowired
	ImportJobRepository jobs;

	@Autowired
	IngestionRepository data;

	@Autowired
	FakeOpenF1Api api;

	@Test
	void listsSessionsAndDrivers() {
		data.upsertSession(api.session(SESSION).orElseThrow());
		importer.run(jobs.create(SESSION));

		List<Map<String, Object>> sessions = http().get()
			.uri("/api/sessions")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		assertThat(sessions).anySatisfy(s -> assertThat(s).containsEntry("sessionKey", SESSION)
			.containsEntry("imported", true)
			.containsKey("totalLaps"));

		List<Map<String, Object>> drivers = http().get()
			.uri("/api/sessions/{key}/drivers", SESSION)
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		assertThat(drivers).extracting(d -> d.get("driverNumber")).containsExactly(1, 4, 16);
		assertThat(drivers.getFirst()).containsKeys("acronym", "teamColour");

		List<Map<String, Object>> laps = http().get()
			.uri("/api/sessions/{key}/laps?driver=4", SESSION)
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		assertThat(laps).isNotEmpty().allSatisfy(l -> assertThat(l).containsKeys("lapNumber", "seconds", "compound"));
		List<Map<String, Object>> early = http().get()
			.uri("/api/sessions/{key}/laps?driver=4&until={until}", SESSION, laps.get(1).get("completedAt"))
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		assertThat(early).hasSize(2);

		Map<String, Object> track = http().get().uri("/api/sessions/{key}/track", SESSION).retrieve().body(Map.class);
		assertThat(track).containsKeys("driverNumber", "lapNumber");
		assertThat((List<?>) track.get("points")).isNotEmpty();
		assertThat(http().get().uri("/api/sessions/999999/track").retrieve().toBodilessEntity().getStatusCode().value())
			.isEqualTo(404);

		assertThat(http().get().uri("/api/sessions/999999/drivers").retrieve().toBodilessEntity().getStatusCode().value())
			.isEqualTo(404);
	}

	private RestClient http() {
		return RestClient.builder()
			.baseUrl("http://localhost:" + port)
			.defaultStatusHandler(HttpStatusCode::isError, (req, res) -> {
			})
			.build();
	}

}
