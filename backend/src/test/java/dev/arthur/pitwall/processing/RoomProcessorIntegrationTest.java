package dev.arthur.pitwall.processing;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.core.StringRedisTemplate;

import dev.arthur.pitwall.IntegrationTest;
import dev.arthur.pitwall.replay.EventPublisher;
import dev.arthur.pitwall.replay.ReplayEvent;
import dev.arthur.pitwall.shared.RedisKeys;
import tools.jackson.databind.json.JsonMapper;

/**
 * Processador contra um Redis real, chamado passo a passo (sem a thread de loop).
 */
@IntegrationTest
class RoomProcessorIntegrationTest {

	private static final Instant T0 = Instant.parse("2025-11-09T17:30:00Z");

	@Autowired
	StringRedisTemplate redis;

	@Autowired
	EventPublisher publisher;

	@Autowired
	RaceStateStore store;

	@Autowired
	JsonMapper json;

	@Autowired
	ProcessingProperties properties;

	@Test
	void buildsStatePublishesUpdatesAndAcknowledgesEverything() {
		UUID room = UUID.randomUUID();
		publish(room, position(4, 1), position(81, 2), interval(81, 1.25, 1.25), lap(81, 30, 72.418));

		RoomProcessor processor = newProcessor(room);
		processor.recover();
		processor.processNext(ReadOffset.lastConsumed());

		Map<String, Object> snapshot = store.snapshot(room).orElseThrow();
		List<Map<String, Object>> drivers = (List<Map<String, Object>>) snapshot.get("drivers");
		assertThat(drivers).extracting(d -> d.get("driverNumber")).containsExactly(4, 81);
		assertThat(drivers.get(1)).containsEntry("interval", 1.25).containsEntry("lastLap", 72.418).containsEntry("lap", 31);
		assertThat(snapshot).containsEntry("kind", "SNAPSHOT").containsEntry("seq", 2);

		assertThat(updates(room)).extracting(u -> u.get("kind")).containsExactly("DRIVER_UPDATE", "DRIVER_UPDATE");
		assertThat(updates(room)).extracting(u -> u.get("seq")).containsExactly(1, 2);
		assertThat(pending(room)).isZero();
	}

	@Test
	void reprocessesMessagesLeftPendingByACrashedConsumer() {
		UUID room = UUID.randomUUID();
		newProcessor(room).createGroup();
		publish(room, position(1, 1), position(16, 2));

		// Simula um consumidor que leu e caiu antes do ACK.
		redis.opsForStream()
			.read(Consumer.from(RedisKeys.PROCESSORS_GROUP, RoomProcessor.CONSUMER), StreamReadOptions.empty().count(10),
					StreamOffset.create(RedisKeys.events(room), ReadOffset.lastConsumed()));
		assertThat(pending(room)).isEqualTo(2);

		newProcessor(room).recover();

		assertThat(pending(room)).isZero();
		assertThat((List<?>) store.snapshot(room).orElseThrow().get("drivers")).hasSize(2);
	}

	@Test
	void restartedProcessorContinuesTheSequence() {
		UUID room = UUID.randomUUID();
		publish(room, position(1, 1));
		RoomProcessor first = newProcessor(room);
		first.recover();
		first.processNext(ReadOffset.lastConsumed());

		publish(room, position(1, 2));
		RoomProcessor second = newProcessor(room);
		second.recover();
		second.processNext(ReadOffset.lastConsumed());

		assertThat(updates(room)).extracting(u -> u.get("seq")).containsExactly(1, 2);
	}

	@Test
	void consumerLagCountsUndeliveredAndUnacknowledgedEvents() {
		UUID room = UUID.randomUUID();
		assertThat(ProcessingManager.lag(redis, room)).as("sem stream").isZero();
		RoomProcessor processor = newProcessor(room);
		processor.createGroup();
		publish(room, position(1, 1), position(16, 2), position(44, 3));
		assertThat(ProcessingManager.lag(redis, room)).as("não entregues").isEqualTo(3);

		// Lidos sem ACK (consumidor caiu no meio): continuam contando, como pendentes.
		redis.opsForStream()
			.read(Consumer.from(RedisKeys.PROCESSORS_GROUP, RoomProcessor.CONSUMER), StreamReadOptions.empty().count(2),
					StreamOffset.create(RedisKeys.events(room), ReadOffset.lastConsumed()));
		assertThat(ProcessingManager.lag(redis, room)).as("1 não entregue + 2 pendentes").isEqualTo(3);

		processor.recover();
		processor.processNext(ReadOffset.lastConsumed());
		assertThat(ProcessingManager.lag(redis, room)).as("tudo confirmado").isZero();
	}

	private RoomProcessor newProcessor(UUID room) {
		return new RoomProcessor(room, redis, store, json, properties);
	}

	private void publish(UUID room, ReplayEvent... events) {
		publisher.publish(room, List.of(events));
	}

	private static ReplayEvent position(int driver, int position) {
		return new ReplayEvent(1, 0, "POSITION", 9869, driver, T0, "{\"position\": " + position + "}");
	}

	private static ReplayEvent interval(int driver, double gap, double ahead) {
		return new ReplayEvent(1, 0, "INTERVAL", 9869, driver, T0.plusSeconds(1),
				"{\"gapToLeader\": " + gap + ", \"interval\": " + ahead + ", \"lapsDown\": null}");
	}

	private static ReplayEvent lap(int driver, int lapNumber, double seconds) {
		return new ReplayEvent(1, 0, "LAP_COMPLETED", 9869, driver, T0.plusSeconds(2),
				"{\"lapNumber\": " + lapNumber + ", \"lapDuration\": " + seconds + ", \"isPitOutLap\": false}");
	}

	private long pending(UUID room) {
		return redis.opsForStream().pending(RedisKeys.events(room), RedisKeys.PROCESSORS_GROUP).getTotalPendingMessages();
	}

	@SuppressWarnings("unchecked")
	private List<Map<String, Object>> updates(UUID room) {
		List<MapRecord<String, Object, Object>> records = redis.opsForStream()
			.range(RedisKeys.updates(room), Range.unbounded());
		return records.stream()
			.map(r -> (Map<String, Object>) json.readValue((String) r.getValue().get(RaceStateStore.UPDATE_FIELD), Map.class))
			.toList();
	}

}
