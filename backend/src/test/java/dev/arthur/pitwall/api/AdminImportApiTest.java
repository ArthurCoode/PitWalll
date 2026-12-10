package dev.arthur.pitwall.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

import dev.arthur.pitwall.IntegrationTest;
import dev.arthur.pitwall.ingestion.FakeOpenF1Api;

/**
 * Exercita as rotas de admin por HTTP de verdade, com o import rodando em segundo plano.
 */
@IntegrationTest
class AdminImportApiTest {

	@Value("${local.server.port}")
	int port;

	@Test
	void rejectsRequestsWithoutValidToken() {
		assertThat(post(null, "{\"sessionKey\": 2001}").getStatusCode().value()).isEqualTo(401);
		assertThat(post("errado", "{\"sessionKey\": 2001}").getStatusCode().value()).isEqualTo(401);
	}

	@Test
	void validatesTheRequestBody() {
		ResponseEntity<Map> response = post(IntegrationTest.ADMIN_TOKEN, "{\"sessionKey\": -1}");

		assertThat(response.getStatusCode().value()).isEqualTo(400);
	}

	@Test
	void returnsNotFoundForUnknownSession() {
		ResponseEntity<Map> response = post(IntegrationTest.ADMIN_TOKEN,
				"{\"sessionKey\": " + FakeOpenF1Api.MISSING_SESSION + "}");

		assertThat(response.getStatusCode().value()).isEqualTo(404);
	}

	@Test
	void startsImportInBackgroundAndReportsProgressUntilDone() throws InterruptedException {
		ResponseEntity<Map> accepted = post(IntegrationTest.ADMIN_TOKEN, "{\"sessionKey\": 2002}");

		assertThat(accepted.getStatusCode().value()).isEqualTo(202);
		String id = (String) accepted.getBody().get("id");

		String status = null;
		Instant deadline = Instant.now().plus(Duration.ofSeconds(30));
		while (Instant.now().isBefore(deadline)) {
			status = (String) http().get()
				.uri("/api/admin/imports/{id}", id)
				.header(AdminTokenInterceptor.HEADER, IntegrationTest.ADMIN_TOKEN)
				.retrieve()
				.body(Map.class)
				.get("status");
			if ("DONE".equals(status) || "FAILED".equals(status)) {
				break;
			}
			Thread.sleep(100);
		}
		assertThat(status).isEqualTo("DONE");
	}

	private ResponseEntity<Map> post(String token, String body) {
		RestClient.RequestBodySpec request = http().post()
			.uri("/api/admin/imports")
			.contentType(MediaType.APPLICATION_JSON);
		if (token != null) {
			request.header(AdminTokenInterceptor.HEADER, token);
		}
		return request.body(body).retrieve().toEntity(Map.class);
	}

	private RestClient http() {
		return RestClient.builder()
			.baseUrl("http://localhost:" + port)
			.defaultStatusHandler(HttpStatusCode::isError, (req, res) -> {
			})
			.build();
	}

}
