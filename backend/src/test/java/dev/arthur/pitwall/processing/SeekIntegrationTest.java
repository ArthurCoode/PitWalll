package dev.arthur.pitwall.processing;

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
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.core.StringRedisTemplate;

import dev.arthur.pitwall.IntegrationTest;
import dev.arthur.pitwall.MutableClock;
import dev.arthur.pitwall.ingestion.FakeOpenF1Api;
import dev.arthur.pitwall.ingestion.ImportJobRepository;
import dev.arthur.pitwall.ingestion.IngestionRepository;
import dev.arthur.pitwall.ingestion.SessionImporter;
import dev.arthur.pitwall.replay.EventPublisher;
import dev.arthur.pitwall.replay.ReplayEventRepository;
import dev.arthur.pitwall.replay.ReplayRoom;
import dev.arthur.pitwall.replay.VirtualClock;
import dev.arthur.pitwall.shared.RaceHistory;
import dev.arthur.pitwall.shared.RedisKeys;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import tools.jackson.databind.json.JsonMapper;

/**
 * SEEK por reprocessamento, de ponta a ponta (replay + processamento, com banco e Redis reais).
 *
 * <p>A propriedade central: pular para T dá o mesmo estado que tocar até T.
 */
@IntegrationTest
class SeekIntegrationTest {

	private static final int SESSION_KEY = 3001;

	private static final Instant START = FakeOpenF1Api.SESSION_START.minus(Duration.ofMinutes(5));

	private static final Instant END = FakeOpenF1Api.SESSION_START.plus(Duration.ofHours(1));

	/** Depois do pit stop (4 min) e do safety car (5 min) do fake. */
	private static final Instant TARGET = FakeOpenF1Api.SESSION_START.plus(Duration.ofMinutes(11));

	/** Antes da volta 3 do fake terminar (~12:07:15), para haver deltas depois do snapshot. */
	private static final Instant MID_RACE = FakeOpenF1Api.SESSION_START.plusSeconds(330);

	@Autowired
	ReplayEventRepository events;

	@Autowired
	EventPublisher publisher;

	@Autowired
	RaceHistory history;

	@Autowired
	StringRedisTemplate redis;

	@Autowired
	RaceStateStore store;

	@Autowired
	JsonMapper json;

	@Autowired
	ProcessingProperties properties;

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
	@SuppressWarnings("unchecked")
	void seekingToAPointGivesTheSameStateAsPlayingUpToIt() {
		ensureImported();
		ReplayRoom played = newRoom();
		played.play();
		real.advance(Duration.between(START, TARGET).dividedBy(10));
		played.tick();
		Map<String, Object> playedState = process(played.id());

		ReplayRoom jumped = newRoom();
		jumped.seek(TARGET);
		Map<String, Object> jumpedState = process(jumped.id());

		assertThat(jumpedState).containsEntry("epoch", 1).containsEntry("virtualTime", TARGET.toString());
		assertThat(jumpedState.get("race")).isEqualTo(playedState.get("race"));
		assertThat((List<Map<String, Object>>) jumpedState.get("drivers")).isNotEmpty()
			.isEqualTo(playedState.get("drivers"));
		assertThat(feedMessages(jumpedState)).isNotEmpty().isEqualTo(feedMessages(playedState));
	}

	@Test
	@SuppressWarnings("unchecked")
	void seekPublishesASnapshotOfTheNewEpochAndTheRoomContinuesFromThere() {
		ensureImported();
		ReplayRoom room = newRoom();
		RoomProcessor processor = processor(room.id());
		processor.recover();
		room.tick();
		drain(processor);

		room.seek(MID_RACE);
		drain(processor);
		room.play();
		// 12 s reais a 10x = 2 min de corrida: cobre uma volta completa do fake.
		real.advance(Duration.ofSeconds(12));
		room.tick();
		drain(processor);

		List<Map<String, Object>> updates = updates(room.id());
		Map<String, Object> snapshot = updates.stream().filter(u -> "SNAPSHOT".equals(u.get("kind"))).findFirst().orElseThrow();
		assertThat(snapshot).containsEntry("epoch", 1);
		long snapshotSeq = ((Number) snapshot.get("seq")).longValue();
		// Tudo o que vem depois do snapshot é da época nova, com seq contínuo.
		List<Map<String, Object>> after = updates.subList(updates.indexOf(snapshot) + 1, updates.size());
		assertThat(after).isNotEmpty().allSatisfy(u -> assertThat(u).containsEntry("epoch", 1));
		assertThat(((Number) after.getFirst().get("seq")).longValue()).isEqualTo(snapshotSeq + 1);
		assertThat(store.snapshot(room.id()).orElseThrow()).containsEntry("epoch", 1);
		assertThat(room.status().epoch()).isEqualTo(1);
		assertThat(room.status().virtualTime()).isEqualTo(MID_RACE.plusSeconds(120));
	}

	@Test
	void lapTargetIsWhenTheLeaderCompletesThePreviousLap() {
		ensureImported();

		// Volta 2 do fake começa 12:04 e dura 75,123 s.
		assertThat(events.findLapStart(SESSION_KEY, 3))
			.hasValue(FakeOpenF1Api.SESSION_START.plus(Duration.ofMinutes(4)).plusMillis(75_123));
		assertThat(events.findLapStart(SESSION_KEY, 1)).hasValue(FakeOpenF1Api.SESSION_START.plus(Duration.ofMinutes(2)));
		assertThat(events.findLapStart(SESSION_KEY, 99)).isEmpty();
	}

	@Test
	void seekIsClampedToTheReplayInterval() {
		ensureImported();
		ReplayRoom room = newRoom();

		room.seek(END.plus(Duration.ofHours(2)));
		assertThat(room.status().virtualTime()).isEqualTo(END);

		room.seek(START.minus(Duration.ofHours(2)));
		assertThat(room.status().virtualTime()).isEqualTo(START);
		assertThat(room.status().epoch()).isEqualTo(2);
	}

	private Map<String, Object> process(UUID room) {
		RoomProcessor processor = processor(room);
		processor.recover();
		drain(processor);
		return store.snapshot(room).orElseThrow();
	}

	private static void drain(RoomProcessor processor) {
		while (processor.processNext(ReadOffset.lastConsumed()) > 0) {
			// até esvaziar o stream
		}
	}

	private RoomProcessor processor(UUID room) {
		return new RoomProcessor(room, SESSION_KEY, redis, store, json, properties, null, history, new SimpleMeterRegistry());
	}

	@SuppressWarnings("unchecked")
	private static List<String> feedMessages(Map<String, Object> snapshot) {
		return ((List<Map<String, Object>>) snapshot.get("feed")).stream()
			.map(f -> f.get("kind") + ":" + f.getOrDefault("message", f.get("type")))
			.toList();
	}

	@SuppressWarnings("unchecked")
	private List<Map<String, Object>> updates(UUID room) {
		List<MapRecord<String, Object, Object>> records = redis.opsForStream()
			.range(RedisKeys.updates(room), Range.unbounded());
		return records.stream()
			.map(r -> (Map<String, Object>) json.readValue((String) r.getValue().get(RaceStateStore.UPDATE_FIELD),
					Map.class))
			.toList();
	}

	private ReplayRoom newRoom() {
		return new ReplayRoom(UUID.randomUUID(), SESSION_KEY, START, END, new VirtualClock(real, START, 10), events,
				publisher, Duration.ofSeconds(5));
	}

	private void ensureImported() {
		if (events.findSession(SESSION_KEY).map(ReplayEventRepository.ReplaySession::imported).orElse(false)) {
			return;
		}
		data.upsertSession(api.session(SESSION_KEY).orElseThrow());
		importer.run(jobs.create(SESSION_KEY));
	}

}
