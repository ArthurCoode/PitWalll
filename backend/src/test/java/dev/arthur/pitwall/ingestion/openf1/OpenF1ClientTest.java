package dev.arthur.pitwall.ingestion.openf1;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.web.client.RestClient;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.github.tomakehurst.wiremock.stubbing.Scenario;

/**
 * Testa o cliente HTTP de verdade contra um servidor falso (WireMock), com respostas reais da OpenF1
 * salvas em {@code src/test/resources/openf1}. Nenhum teste chama a API real.
 */
class OpenF1ClientTest {

	@RegisterExtension
	static WireMockExtension openF1 = WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

	private final List<Duration> sleeps = new ArrayList<>();

	private final OpenF1Client client = new OpenF1Client(
			OpenF1Configuration.restClient(RestClient.builder(), new OpenF1Properties(openF1.baseUrl(), 3, 30, 2,
					Duration.ofSeconds(1), Duration.ofSeconds(4), Duration.ofSeconds(2), Duration.ofSeconds(5))),
			() -> {
			}, new RetryPolicy(2, Duration.ofSeconds(1), Duration.ofSeconds(4)), sleeps::add);

	@Test
	void parsesRealSessionPayloadIgnoringUnknownFields() {
		openF1.stubFor(get(urlPathEqualTo("/sessions")).willReturn(okJson(fixture("sessions-9869.json"))));

		OpenF1Session session = client.session(9869).orElseThrow();

		assertThat(session.sessionKey()).isEqualTo(9869);
		assertThat(session.sessionName()).isEqualTo("Race");
		assertThat(session.circuitShortName()).isEqualTo("Interlagos");
		assertThat(session.dateStart()).isEqualTo(Instant.parse("2025-11-09T17:00:00Z"));
	}

	@Test
	void keepsNumericAndLappedGapsFromRealPayload() {
		openF1.stubFor(get(urlPathEqualTo("/intervals")).willReturn(okJson(fixture("intervals-9869.json"))));

		List<OpenF1Interval> intervals = client.intervals(9869, Instant.parse("2025-11-09T16:00:00Z"),
				Instant.parse("2025-11-09T19:00:00Z"));

		assertThat(intervals).extracting(i -> GapValue.parse(i.gapToLeader()))
			.contains(new GapValue(null, 1), new GapValue(new BigDecimal("0.19"), null));
		assertThat(intervals).anyMatch(i -> i.interval() == null);
	}

	@Test
	void sendsDateFiltersAsHalfOpenInterval() {
		openF1.stubFor(get(urlPathEqualTo("/location")).willReturn(okJson(fixture("location-9869.json"))));

		List<OpenF1Location> rows = client.locations(9869, Instant.parse("2025-11-09T17:30:00Z"),
				Instant.parse("2025-11-09T17:45:00Z"));

		assertThat(rows).hasSize(3);
		String url = openF1.getAllServeEvents().getFirst().getRequest().getUrl();
		assertThat(url).isEqualTo(
				"/location?session_key=9869&date%3E=2025-11-09T17:30:00Z&date%3C2025-11-09T17:45:00Z");
	}

	@Test
	void treatsNoResultsAsEmptyList() {
		openF1.stubFor(get(urlPathEqualTo("/pit"))
			.willReturn(aResponse().withStatus(404).withBody("{\"detail\":\"No results found.\"}")));

		assertThat(client.pits(9869)).isEmpty();
	}

	@Test
	void retriesAfterTooManyRequestsHonoringRetryAfter() {
		openF1.stubFor(get(urlPathEqualTo("/drivers")).inScenario("rate limit")
			.whenScenarioStateIs(Scenario.STARTED)
			.willReturn(aResponse().withStatus(429).withHeader("Retry-After", "3"))
			.willSetStateTo("liberado"));
		openF1.stubFor(get(urlPathEqualTo("/drivers")).inScenario("rate limit")
			.whenScenarioStateIs("liberado")
			.willReturn(okJson(fixture("drivers-9869.json"))));

		assertThat(client.drivers(9869)).hasSize(3);
		assertThat(sleeps).containsExactly(Duration.ofSeconds(3));
		openF1.verify(2, getRequestedFor(urlPathEqualTo("/drivers")));
	}

	@Test
	void givesUpAfterMaxRetriesOnServerError() {
		openF1.stubFor(get(urlPathEqualTo("/laps")).willReturn(aResponse().withStatus(503)));

		assertThatThrownBy(() -> client.laps(9869)).isInstanceOf(OpenF1Exception.class)
			.hasMessageContaining("3 tentativas");
		assertThat(sleeps).containsExactly(Duration.ofSeconds(1), Duration.ofSeconds(2));
		openF1.verify(3, getRequestedFor(urlPathEqualTo("/laps")));
	}

	@Test
	void doesNotRetryOtherClientErrors() {
		openF1.stubFor(get(urlPathEqualTo("/stints")).willReturn(aResponse().withStatus(400)));

		assertThatThrownBy(() -> client.stints(9869)).isInstanceOf(OpenF1Exception.class);
		openF1.verify(1, getRequestedFor(urlPathEqualTo("/stints")));
		assertThat(sleeps).isEmpty();
	}

	private static String fixture(String name) {
		try (InputStream in = OpenF1ClientTest.class.getResourceAsStream("/openf1/" + name)) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
		catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

}
