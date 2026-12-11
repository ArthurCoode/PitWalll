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
	@SuppressWarnings("unchecked")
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

		// Telemetria: a volta 2 começa 12:04:00 e dura 75,123 s; o fake amostra a cada 30 s.
		Object lap2Done = laps.get(1).get("completedAt");
		Map<String, Object> telemetry = http().get()
			.uri("/api/sessions/{key}/telemetry?driver=4&lap=2&until={until}", SESSION, lap2Done)
			.retrieve()
			.body(Map.class);
		assertThat(telemetry).containsEntry("lapNumber", 2)
			.containsEntry("compound", "MEDIUM")
			.containsEntry("tyreAge", 1)
			.containsEntry("sector1", 19.1);
		assertThat((List<Map<String, Object>>) telemetry.get("samples")).extracting(s -> s.get("t"))
			.containsExactly(0.0, 30.0, 60.0);
		assertThat((List<Map<String, Object>>) telemetry.get("samples")).first()
			.satisfies(s -> assertThat(s).containsEntry("speed", 300).containsEntry("gear", 8));
		assertThat((List<?>) telemetry.get("locations")).hasSize(3);
		// A volta 3 ainda não terminou nesse instante: não existe para o cliente.
		assertThat(http().get()
			.uri("/api/sessions/{key}/telemetry?driver=4&lap=3&until={until}", SESSION, lap2Done)
			.retrieve()
			.toBodilessEntity()
			.getStatusCode()
			.value()).isEqualTo(404);

		// Estratégia: o stint (voltas 1 a 3) aparece cortado na última volta completada.
		List<Map<String, Object>> strategy = http().get()
			.uri("/api/sessions/{key}/strategy?until={until}", SESSION, lap2Done)
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		assertThat(strategy).hasSize(3)
			.allSatisfy(s -> assertThat(s).containsEntry("compound", "MEDIUM")
				.containsEntry("lapStart", 1)
				.containsEntry("lapEnd", 2));

		// Gaps: a volta 1 termina quando a 2 começa (12:04); a 2 termina às 12:06, depois do corte.
		List<Map<String, Object>> gaps = http().get()
			.uri("/api/sessions/{key}/gaps?until={until}", SESSION, lap2Done)
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		assertThat(gaps).hasSize(3)
			.allSatisfy(g -> assertThat(g).containsEntry("lapNumber", 1).containsEntry("gap", 0.0));

		// Setores: última volta completada (a 2) e os melhores até aqui.
		List<Map<String, Object>> sectors = http().get()
			.uri("/api/sessions/{key}/sectors?until={until}", SESSION, lap2Done)
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		assertThat(sectors).hasSize(3)
			.allSatisfy(s -> assertThat(s).containsEntry("lapNumber", 2)
				.containsEntry("sector1", 19.1)
				.containsEntry("personalBest2", 38.9)
				.containsEntry("sessionBest3", 17.1));

		// Perda no pit: a única parada não tem voltas limpas de referência, então ainda não há estimativa.
		Map<String, Object> pitLoss = http().get()
			.uri("/api/sessions/{key}/pit-loss?until={until}", SESSION, lap2Done)
			.retrieve()
			.body(Map.class);
		assertThat(pitLoss).containsEntry("seconds", null).containsEntry("stops", 0);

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
