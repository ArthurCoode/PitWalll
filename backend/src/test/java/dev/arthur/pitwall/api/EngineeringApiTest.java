package dev.arthur.pitwall.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.web.client.RestClient;

import dev.arthur.pitwall.IntegrationTest;
import dev.arthur.pitwall.replay.EventPublisher;
import dev.arthur.pitwall.replay.ReplayEvent;

/**
 * {@code @AutoConfigureMetrics}: nos testes, o Spring Boot desliga a exportação de métricas (o
 * {@code /actuator/prometheus}) por padrão; aqui ela é justamente o que está sendo testado.
 */
@IntegrationTest
@AutoConfigureMetrics
class EngineeringApiTest {

	@Value("${local.server.port}")
	int port;

	@Autowired
	EventPublisher publisher;

	@Test
	@SuppressWarnings("unchecked")
	void summaryReflectsPublishedEvents() {
		Map<String, Object> before = summary();
		UUID room = UUID.randomUUID();
		Instant t = Instant.parse("2025-11-09T17:30:00Z");
		publisher.publish(room, List.of(new ReplayEvent(1, 0, "POSITION", 1, 4, t, "{\"position\": 1}"),
				new ReplayEvent(1, 0, "POSITION", 1, 81, t, "{\"position\": 2}"),
				new ReplayEvent(1, 0, "WEATHER", 1, null, t, "{}")));
		publisher.discard(room);

		Map<String, Object> after = summary();
		assertThat(number(after, "eventsPublished") - number(before, "eventsPublished")).isEqualTo(3);
		Map<String, Number> byType = (Map<String, Number>) after.get("eventsPublishedByType");
		Map<String, Number> byTypeBefore = (Map<String, Number>) before.get("eventsPublishedByType");
		assertThat(byType.get("POSITION").longValue() - byTypeBefore.getOrDefault("POSITION", 0).longValue())
			.isEqualTo(2);
		assertThat(after).containsKeys("eventsProcessed", "consumerLag", "wsConnections", "activeRooms",
				"processingP95Ms", "heapUsedBytes", "uptimeSeconds", "timestamp");
		assertThat(number(after, "heapUsedBytes")).isPositive();
	}

	@Test
	void prometheusExposesTheCustomMetrics() {
		String scrape = http().get().uri("/actuator/prometheus").retrieve().body(String.class);

		assertThat(scrape).contains("pitwall_consumer_lag", "pitwall_ws_connections", "pitwall_rooms_active");
	}

	private Map<String, Object> summary() {
		return http().get().uri("/api/engineering").retrieve().body(Map.class);
	}

	private static long number(Map<String, Object> map, String key) {
		return ((Number) map.get(key)).longValue();
	}

	private RestClient http() {
		return RestClient.create("http://localhost:" + port);
	}

}
