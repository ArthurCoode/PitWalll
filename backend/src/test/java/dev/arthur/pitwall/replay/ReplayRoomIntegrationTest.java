package dev.arthur.pitwall.replay;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.core.StringRedisTemplate;

import dev.arthur.pitwall.IntegrationTest;
import dev.arthur.pitwall.MutableClock;
import dev.arthur.pitwall.ingestion.FakeOpenF1Api;
import dev.arthur.pitwall.ingestion.ImportJobRepository;
import dev.arthur.pitwall.ingestion.IngestionRepository;
import dev.arthur.pitwall.ingestion.SessionImporter;
import dev.arthur.pitwall.shared.RedisKeys;
import tools.jackson.databind.json.JsonMapper;

/**
 * Motor de replay com banco e Redis reais, mas relógio controlado: o teste decide quanto tempo passa
 * e chama {@code tick()} na mão. Nada aqui depende de sleep, então o resultado é sempre o mesmo.
 */
@IntegrationTest
class ReplayRoomIntegrationTest {

	private static final int SESSION_KEY = 3001;

	/** Início do replay no fake: 12:00 menos o lead-in de 5 min. */
	private static final Instant START = FakeOpenF1Api.SESSION_START.minus(Duration.ofMinutes(5));

	private static final Instant END = FakeOpenF1Api.SESSION_START.plus(Duration.ofHours(1));

	@Autowired
	ReplayEventRepository events;

	@Autowired
	EventPublisher publisher;

	@Autowired
	StringRedisTemplate redis;

	@Autowired
	JsonMapper json;

	@Autowired
	SessionImporter importer;

	@Autowired
	ImportJobRepository jobs;

	@Autowired
	IngestionRepository data;

	@Autowired
	FakeOpenF1Api api;

	private final MutableClock real = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));

	@Test
	void pausedRoomPublishesOnlyTheStartingState() {
		ReplayRoom room = newRoom(1);

		real.advance(Duration.ofMinutes(10));

		int baseline = events.findBaseline(SESSION_KEY, 0, START).size();
		assertThat(room.tick()).isEqualTo(baseline);
		assertThat(room.tick()).isZero();
		assertThat(stream(room)).hasSize(baseline);
	}

	@Test
	void startingStateCarriesTheLastValueOfEachDriverBeforeTheWindow() {
		List<ReplayEvent> baseline = events.findBaseline(SESSION_KEY, 0, START);

		// Um evento por piloto para posição e intervalo, mais o último clima; tudo antes do início.
		assertThat(baseline).filteredOn(e -> e.type().equals("POSITION"))
			.extracting(ReplayEvent::driverNumber)
			.containsExactlyInAnyOrder(1, 4, 16);
		assertThat(baseline).filteredOn(e -> e.type().equals("INTERVAL")).hasSize(3);
		assertThat(baseline).filteredOn(e -> e.type().equals("WEATHER")).hasSize(1);
		assertThat(baseline).allSatisfy(e -> assertThat(e.ts()).isBeforeOrEqualTo(START));
	}

	@Test
	void publishesExactlyTheEventsUpToTheVirtualTimeInChronologicalOrder() {
		ReplayRoom room = newRoom(1);
		room.play();
		// 10 min a partir de 11:55 cobrem a largada (12:00): há clima, direção de prova e posições.
		real.advance(Duration.ofMinutes(10));

		int published = room.tick();

		int baseline = events.findBaseline(SESSION_KEY, 0, START).size();
		List<ReplayEvent> expected = events.findBetween(SESSION_KEY, 0, START, START.plus(Duration.ofMinutes(10)));
		List<Map<String, Object>> streamed = stream(room);
		assertThat(published).isEqualTo(baseline + expected.size()).isGreaterThan(baseline);
		assertThat(streamed).extracting(e -> e.get("ts")).isSortedAccordingTo((a, b) -> ((String) a).compareTo((String) b));
		assertThat(streamed).extracting(e -> e.get("type")).contains("LOCATION", "INTERVAL", "WEATHER", "RACE_CONTROL", "POSITION");
	}

	@Test
	void eventsFollowTheVersionedContract() {
		ReplayRoom room = newRoom(1);
		room.play();
		real.advance(Duration.ofMinutes(10));
		room.tick();

		Map<String, Object> lapCompleted = stream(room).stream()
			.filter(e -> "LAP_COMPLETED".equals(e.get("type")))
			.findFirst()
			.orElseThrow();

		assertThat(lapCompleted).containsEntry("v", 1).containsEntry("epoch", 0).containsEntry("sessionKey", SESSION_KEY);
		assertThat(lapCompleted.get("ts")).isInstanceOf(String.class);
		assertThat((Map<String, Object>) lapCompleted.get("payload")).containsKeys("lapNumber", "lapDuration",
				"sector1", "isPitOutLap");
	}

	@Test
	void speedMultipliesHowMuchRaceTimeEachRealSecondCovers() {
		ReplayRoom room = newRoom(10);
		room.play();
		real.advance(Duration.ofSeconds(6));
		room.tick();

		assertThat(room.status().virtualTime()).isEqualTo(START.plusSeconds(60));
		assertThat(stream(room)).hasSize(events.findBaseline(SESSION_KEY, 0, START).size()
				+ events.findBetween(SESSION_KEY, 0, START, START.plusSeconds(60)).size());
	}

	@Test
	void sameStepsProduceTheSameSequence() {
		ReplayRoom first = newRoom(10);
		ReplayRoom second = newRoom(10);
		for (ReplayRoom room : List.of(first, second)) {
			room.play();
		}
		for (int i = 0; i < 20; i++) {
			real.advance(Duration.ofMillis(100 + 37L * i));
			first.tick();
			second.tick();
		}

		assertThat(stream(first)).isNotEmpty().isEqualTo(stream(second));
	}

	@Test
	void stopsAtTheEndOfTheSession() {
		ReplayRoom room = newRoom(10);
		room.play();
		real.advance(Duration.ofHours(1));
		room.tick();

		assertThat(room.status().finished()).isTrue();
		assertThat(room.status().playing()).isFalse();
		assertThat(room.status().virtualTime()).isEqualTo(END);
		int total = stream(room).size();

		real.advance(Duration.ofMinutes(5));
		room.play();
		assertThat(room.tick()).isZero();
		assertThat(stream(room)).hasSize(total);
	}

	private ReplayRoom newRoom(int speed) {
		ensureImported();
		return new ReplayRoom(UUID.randomUUID(), SESSION_KEY, START, END, new VirtualClock(real, START, speed), events,
				publisher, Duration.ofSeconds(5));
	}

	private void ensureImported() {
		if (events.findSession(SESSION_KEY).map(ReplayEventRepository.ReplaySession::imported).orElse(false)) {
			return;
		}
		data.upsertSession(api.session(SESSION_KEY).orElseThrow());
		importer.run(jobs.create(SESSION_KEY));
	}

	@SuppressWarnings("unchecked")
	private List<Map<String, Object>> stream(ReplayRoom room) {
		List<MapRecord<String, Object, Object>> records = redis.opsForStream()
			.range(RedisKeys.events(room.id()), Range.unbounded());
		return records.stream()
			.map(r -> (Map<String, Object>) json.readValue((String) r.getValue().get("event"), Map.class))
			.toList();
	}

}
