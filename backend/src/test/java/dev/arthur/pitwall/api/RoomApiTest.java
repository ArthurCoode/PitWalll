package dev.arthur.pitwall.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

import dev.arthur.pitwall.IntegrationTest;
import dev.arthur.pitwall.ingestion.FakeOpenF1Api;
import dev.arthur.pitwall.ingestion.ImportJobRepository;
import dev.arthur.pitwall.ingestion.IngestionRepository;
import dev.arthur.pitwall.ingestion.SessionImporter;

@IntegrationTest
class RoomApiTest {

	private static final int IMPORTED = 4001;

	private static final int NOT_IMPORTED = 4002;

	@Value("${local.server.port}")
	int port;

	@Autowired
	StringRedisTemplate redis;

	@Autowired
	SessionImporter importer;

	@Autowired
	ImportJobRepository jobs;

	@Autowired
	IngestionRepository data;

	@Autowired
	FakeOpenF1Api api;

	@Test
	void fullRoomLifecycle() throws InterruptedException {
		importSession(IMPORTED);

		ResponseEntity<Map> created = post("/api/rooms", "{\"sessionKey\": " + IMPORTED + ", \"speed\": 10}");
		assertThat(created.getStatusCode().value()).isEqualTo(201);
		assertThat(created.getBody()).containsEntry("playing", false).containsEntry("speed", 10);
		String id = (String) created.getBody().get("id");

		assertThat(command(id, "{\"cmd\": \"PLAY\"}").getBody()).containsEntry("playing", true);
		// A 10x, a primeira amostra do fake (30 s de corrida depois do início) sai em ~3 s reais.
		for (int i = 0; i < 100 && !redis.hasKey("pitwall:events:" + id); i++) {
			Thread.sleep(100);
		}
		assertThat(redis.hasKey("pitwall:events:" + id)).isTrue();

		assertThat(command(id, "{\"cmd\": \"SPEED\", \"value\": 5}").getBody()).containsEntry("speed", 5);
		assertThat(command(id, "{\"cmd\": \"SPEED\", \"value\": 7}").getStatusCode().value()).isEqualTo(400);
		assertThat(command(id, "{\"cmd\": \"SEEK\", \"lap\": 40}").getStatusCode().value()).isEqualTo(400);
		assertThat(command(id, "{\"cmd\": \"PAUSE\"}").getBody()).containsEntry("playing", false);

		assertThat(http().delete().uri("/api/rooms/{id}", id).retrieve().toBodilessEntity().getStatusCode().value())
			.isEqualTo(204);
		assertThat(redis.hasKey("pitwall:events:" + id)).isFalse();
		assertThat(http().get().uri("/api/rooms/{id}", id).retrieve().toBodilessEntity().getStatusCode().value())
			.isEqualTo(404);
	}

	@Test
	void refusesSessionsThatWereNotImported() {
		data.upsertSession(api.session(NOT_IMPORTED).orElseThrow());

		assertThat(post("/api/rooms", "{\"sessionKey\": " + NOT_IMPORTED + "}").getStatusCode().value()).isEqualTo(409);
		assertThat(post("/api/rooms", "{\"sessionKey\": 999999}").getStatusCode().value()).isEqualTo(409);
	}

	private void importSession(int sessionKey) {
		data.upsertSession(api.session(sessionKey).orElseThrow());
		importer.run(jobs.create(sessionKey));
	}

	private ResponseEntity<Map> command(String id, String body) {
		return post("/api/rooms/" + id + "/commands", body);
	}

	private ResponseEntity<Map> post(String path, String body) {
		return http().post().uri(path).contentType(MediaType.APPLICATION_JSON).body(body).retrieve().toEntity(Map.class);
	}

	private RestClient http() {
		return RestClient.builder()
			.baseUrl("http://localhost:" + port)
			.defaultStatusHandler(HttpStatusCode::isError, (req, res) -> {
			})
			.build();
	}

}
