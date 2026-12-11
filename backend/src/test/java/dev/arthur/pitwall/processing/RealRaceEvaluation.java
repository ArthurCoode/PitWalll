package dev.arthur.pitwall.processing;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import dev.arthur.pitwall.replay.ReplayEvent;
import dev.arthur.pitwall.replay.ReplayEventRepository;
import tools.jackson.databind.json.JsonMapper;

/**
 * Avaliação das regras contra uma corrida real do banco local (não roda no build).
 *
 * <p>Passa todos os eventos da sessão, na ordem do replay, pelo {@link RaceState} e grava os insights
 * num arquivo JSON, para comparar com o que aconteceu de verdade. Uso:
 *
 * <pre>./mvnw test -Dtest=RealRaceEvaluation -Dpitwall.eval.session=9869 -Dsurefire.failIfNoSpecifiedTests=false</pre>
 */
@EnabledIfSystemProperty(named = "pitwall.eval.session", matches = "\\d+")
class RealRaceEvaluation {

	@Test
	@SuppressWarnings("unchecked")
	void replayWholeRace() throws Exception {
		int session = Integer.parseInt(System.getProperty("pitwall.eval.session"));
		DriverManagerDataSource ds = new DriverManagerDataSource(
				System.getProperty("pitwall.eval.url", "jdbc:postgresql://localhost:5442/pitwall"), "pitwall", "pitwall");
		ReplayEventRepository events = new ReplayEventRepository(JdbcClient.create(ds));
		ReplayEventRepository.ReplaySession s = events.findSession(session).orElseThrow();
		JsonMapper json = JsonMapper.builder().build();

		RaceState state = new RaceState(5, 0.04);
		state.raceDistance(JdbcClient.create(ds).sql("SELECT max(lap_number) FROM laps WHERE session_key = ?")
			.param(session).query(Integer.class).single());
		List<Map<String, Object>> insights = new ArrayList<>();
		long id = 0;
		Instant cursor = s.dateStart().minus(Duration.ofMinutes(5));
		List<ReplayEvent> batch = events.findBaseline(session, 0, cursor);
		while (true) {
			for (ReplayEvent e : batch) {
				if ("LOCATION".equals(e.type())) {
					continue;
				}
				state.apply(new IncomingEvent(new StreamId(1, ++id), 0, e.type(), e.driverNumber(), e.ts(),
						json.readValue(e.payload(), Map.class)));
			}
			for (Map<String, Object> m : state.drain().messages()) {
				if ("INSIGHT".equals(m.get("kind"))) {
					insights.add(m);
				}
			}
			if (!cursor.isBefore(s.dateEnd())) {
				break;
			}
			Instant next = cursor.plusSeconds(5);
			batch = events.findBetween(session, 0, cursor, next);
			cursor = next;
		}
		Path out = Path.of(System.getProperty("pitwall.eval.out", "target/insights-" + session + ".json"));
		Files.writeString(out, json.writerWithDefaultPrettyPrinter().writeValueAsString(insights));
		System.out.println("INSIGHTS: " + insights.size() + " -> " + out.toAbsolutePath());
		for (int n = 1; n <= 99; n++) {
			Map<String, Object> view = state.view(n);
			if (!view.isEmpty()) {
				System.out.println("FINAL " + n + " retired=" + view.get("retired") + " deg=" + view.get("degradation")
						+ " pitWindow=" + view.get("pitWindow"));
			}
		}
	}

}
