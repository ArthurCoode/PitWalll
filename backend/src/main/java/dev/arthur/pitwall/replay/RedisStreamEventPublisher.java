package dev.arthur.pitwall.replay;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.data.redis.connection.RedisStreamCommands.XAddOptions;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import dev.arthur.pitwall.shared.PitwallMetrics;
import dev.arthur.pitwall.shared.RedisKeys;
import io.micrometer.core.instrument.MeterRegistry;
import tools.jackson.databind.json.JsonMapper;

/**
 * Publica os eventos no stream {@code pitwall:events:{roomId}}, um registro por evento com o campo
 * {@code event} contendo o JSON do contrato.
 *
 * <p><b>Pipelining:</b> todos os XADD de um tick vão numa única ida ao Redis, em vez de uma ida por
 * evento. A 10x são centenas de eventos por segundo por sala.
 *
 * <p><b>MAXLEN ~:</b> cada XADD apara o stream para cerca de {@code streamMaxLength} registros. O "~"
 * deixa o Redis aparar em blocos inteiros, o que é bem mais barato que o corte exato. O limite precisa
 * ser maior que o atraso tolerado dos consumidores: o que for aparado antes de ser lido é perdido.
 */
@Component
class RedisStreamEventPublisher implements EventPublisher {

	static final String FIELD = "event";

	private final StringRedisTemplate redis;

	private final JsonMapper json;

	private final XAddOptions trimming;

	private final MeterRegistry metrics;

	RedisStreamEventPublisher(StringRedisTemplate redis, JsonMapper json, ReplayProperties properties,
			MeterRegistry metrics) {
		this.metrics = metrics;
		this.redis = redis;
		this.json = json;
		this.trimming = XAddOptions.maxlen(properties.streamMaxLength()).approximateTrimming(true);
	}

	@Override
	public void publish(UUID roomId, List<ReplayEvent> events) {
		if (events.isEmpty()) {
			return;
		}
		byte[] key = RedisKeys.events(roomId).getBytes(StandardCharsets.UTF_8);
		byte[] field = FIELD.getBytes(StandardCharsets.UTF_8);
		redis.executePipelined((RedisCallback<Object>) connection -> {
			for (ReplayEvent event : events) {
				byte[] value = json.writeValueAsBytes(event);
				connection.streamCommands()
					.xAdd(StreamRecords.rawBytes(Map.of(field, value)).withStreamKey(key), trimming);
			}
			return null;
		});
		events.stream()
			.collect(Collectors.groupingBy(ReplayEvent::type, Collectors.counting()))
			.forEach((type, count) -> metrics.counter(PitwallMetrics.EVENTS_PUBLISHED, "type", type).increment(count));
	}

	@Override
	public void discard(UUID roomId) {
		redis.delete(RedisKeys.events(roomId));
	}

}
