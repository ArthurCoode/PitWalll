package dev.arthur.pitwall.processing;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.connection.stream.StreamInfo;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import dev.arthur.pitwall.shared.PitwallMetrics;
import dev.arthur.pitwall.shared.RaceHistory;
import dev.arthur.pitwall.shared.RedisKeys;
import dev.arthur.pitwall.shared.RoomLifecycle;
import dev.arthur.pitwall.shared.Sleeper;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PreDestroy;
import tools.jackson.databind.json.JsonMapper;

/**
 * Liga um processador a cada sala aberta e desliga quando ela fecha.
 */
@Component
class ProcessingManager {

	private static final Logger log = LoggerFactory.getLogger(ProcessingManager.class);

	private static final Duration STOP_TIMEOUT = Duration.ofSeconds(5);

	private final Map<UUID, Thread> processors = new ConcurrentHashMap<>();

	private final StringRedisTemplate redis;

	private final RaceStateStore store;

	private final JsonMapper json;

	private final ProcessingProperties properties;

	private final JdbcClient jdbc;

	private final RaceHistory history;

	private final MeterRegistry metrics;

	ProcessingManager(StringRedisTemplate redis, RaceStateStore store, JsonMapper json, ProcessingProperties properties,
			JdbcClient jdbc, RaceHistory history, MeterRegistry metrics) {
		this.metrics = metrics;
		Gauge.builder(PitwallMetrics.CONSUMER_LAG, this, ProcessingManager::consumerLag)
			.description("Eventos ainda não confirmados pelos processadores, somando todas as salas")
			.register(metrics);
		this.jdbc = jdbc;
		this.history = history;
		this.redis = redis;
		this.store = store;
		this.json = json;
		this.properties = properties;
	}

	@EventListener
	void onRoomOpened(RoomLifecycle.RoomOpened event) {
		RoomProcessor processor = new RoomProcessor(event.roomId(), event.sessionKey(), redis, store, json, properties,
				raceDistance(event.sessionKey()), history, metrics);
		Thread thread = Thread.ofVirtual()
			.name("processor-" + event.roomId())
			.start(() -> processor.run(Sleeper.SYSTEM));
		processors.put(event.roomId(), thread);
		log.info("Processador iniciado para a sala {}", event.roomId());
	}

	/**
	 * Atraso dos consumidores: para cada sala, {@code lag} (entradas ainda não entregues ao grupo) +
	 * pendentes (entregues, sem ACK), lidos do {@code XINFO GROUPS}. Calculado só quando alguém lê a
	 * métrica (scrape do Prometheus ou a página de engenharia), nunca no caminho do processamento.
	 */
	double consumerLag() {
		return processors.keySet().stream().mapToLong(roomId -> lag(redis, roomId)).sum();
	}

	/** Atraso do processador de uma sala; 0 se o stream ou o grupo ainda não existem (ou já sumiram). */
	static long lag(StringRedisTemplate redis, UUID roomId) {
		try {
			for (StreamInfo.XInfoGroup group : redis.opsForStream().groups(RedisKeys.events(roomId))) {
				if (RedisKeys.PROCESSORS_GROUP.equals(group.groupName())) {
					Object lag = group.getRaw().get("lag");
					return (lag instanceof Number n ? n.longValue() : 0) + group.pendingCount();
				}
			}
		}
		catch (RuntimeException e) {
			// Sala fechando (stream já apagado): não entra na soma.
		}
		return 0;
	}

	/**
	 * Distância da corrida em voltas, que na vida real é conhecida antes da largada. Aqui vem do total
	 * importado (em corrida encurtada por bandeira vermelha, é a distância efetiva).
	 */
	private Integer raceDistance(int sessionKey) {
		return jdbc.sql("SELECT max(lap_number) FROM laps WHERE session_key = ?")
			.param(sessionKey)
			.query(Integer.class)
			.optional()
			.orElse(null);
	}

	/** Para o consumidor antes de apagar as chaves, para ele não recriá-las com uma última escrita. */
	@EventListener
	void onRoomClosed(RoomLifecycle.RoomClosed event) {
		Thread thread = processors.remove(event.roomId());
		if (thread != null) {
			stop(thread);
		}
		store.delete(event.roomId());
	}

	@PreDestroy
	void stopAll() {
		processors.values().forEach(this::stop);
		processors.clear();
	}

	private void stop(Thread thread) {
		thread.interrupt();
		try {
			thread.join(STOP_TIMEOUT);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

}
