package dev.arthur.pitwall.processing;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;

import dev.arthur.pitwall.shared.PitwallMetrics;
import dev.arthur.pitwall.shared.RaceHistory;
import dev.arthur.pitwall.shared.RedisKeys;
import dev.arthur.pitwall.shared.Sleeper;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import tools.jackson.databind.json.JsonMapper;

/**
 * Consumidor único do stream de eventos de uma sala.
 *
 * <p><b>Por que um só:</b> num consumer group, as mensagens são divididas entre os consumidores. Com
 * dois consumidores na mesma sala, eventos do mesmo piloto poderiam ser aplicados fora de ordem. O
 * paralelismo é entre salas (uma virtual thread por sala), nunca dentro de uma sala.
 *
 * <p><b>Recuperação:</b> ao iniciar, lê primeiro as mensagens pendentes deste consumidor (entregues
 * antes, mas sem ACK) e só depois passa para as novas. O {@code lastEventId} do estado descarta as
 * que já tinham sido aplicadas.
 *
 * <p>Lê sem BLOCK, com uma pausa curta quando não há nada: um XREADGROUP com BLOCK prenderia a
 * conexão compartilhada do Redis usada pelo resto da aplicação.
 */
final class RoomProcessor {

	private static final Logger log = LoggerFactory.getLogger(RoomProcessor.class);

	static final String CONSUMER = "processor-1";

	private final UUID roomId;

	private final StringRedisTemplate redis;

	private final RaceStateStore store;

	private final JsonMapper json;

	private final ProcessingProperties properties;

	/** Trocado inteiro a cada SEEK (o estado é reconstruído do zero na época nova). */
	private RaceState state;

	private final int sessionKey;

	private final Integer raceDistance;

	/** Nulo nos testes que não usam SEEK. */
	private final RaceHistory history;

	private final Counter processed;

	private final Timer batchDuration;

	private final String eventsKey;

	RoomProcessor(UUID roomId, StringRedisTemplate redis, RaceStateStore store, JsonMapper json,
			ProcessingProperties properties) {
		this(roomId, 0, redis, store, json, properties, null, null, new SimpleMeterRegistry());
	}

	RoomProcessor(UUID roomId, int sessionKey, StringRedisTemplate redis, RaceStateStore store, JsonMapper json,
			ProcessingProperties properties, Integer raceDistance, RaceHistory history, MeterRegistry metrics) {
		this.processed = metrics.counter(PitwallMetrics.EVENTS_PROCESSED);
		this.batchDuration = Timer.builder(PitwallMetrics.PROCESSING_DURATION)
			.description("Duração de um lote do processador: aplicar os eventos e gravar no Redis")
			.publishPercentiles(0.5, 0.95)
			.register(metrics);
		this.roomId = roomId;
		this.sessionKey = sessionKey;
		this.raceDistance = raceDistance;
		this.history = history;
		this.redis = redis;
		this.store = store;
		this.json = json;
		this.properties = properties;
		this.state = newState();
		this.eventsKey = RedisKeys.events(roomId);
	}

	/** Momento (nanoTime) do último POSITIONS; nulo = ainda nenhum. */
	private Long lastPositionsFlush;

	void run(Sleeper sleeper) {
		MDC.put("roomId", roomId.toString());
		try {
			recover();
			boolean retryPending = false;
			while (!Thread.currentThread().isInterrupted()) {
				int processed;
				try {
					// Depois de uma falha, relê as pendentes: um XREADGROUP com ">" nunca as entregaria de novo.
					processed = processNext(retryPending ? ReadOffset.from("0") : ReadOffset.lastConsumed());
					retryPending = false;
				}
				catch (RuntimeException e) {
					log.error("Falha ao processar lote; os eventos continuam pendentes", e);
					retryPending = true;
					processed = 0;
				}
				if (processed == 0) {
					flushPositionsIfDue();
					sleeper.sleep(properties.pollInterval());
				}
			}
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		finally {
			MDC.clear();
		}
	}

	/**
	 * Lê e processa um lote. Público no pacote para os testes chamarem passo a passo.
	 * @return quantos registros foram lidos
	 */
	int processNext(ReadOffset offset) {
		List<MapRecord<String, Object, Object>> records = redis.opsForStream()
			.read(Consumer.from(RedisKeys.PROCESSORS_GROUP, CONSUMER),
					StreamReadOptions.empty().count(properties.batchSize()), StreamOffset.create(eventsKey, offset));
		if (records == null || records.isEmpty()) {
			return 0;
		}
		long started = System.nanoTime();
		List<String> ackIds = new ArrayList<>(records.size());
		boolean reset = false;
		for (MapRecord<String, Object, Object> record : records) {
			ackIds.add(record.getId().getValue());
			IncomingEvent event = parse(record);
			if (isSeek(event)) {
				rebuild(event);
				reset = true;
			}
			else {
				state.apply(event);
			}
		}
		if (reset) {
			// Os eventos da época nova que vieram no mesmo lote já estão no estado; o snapshot cobre
			// tudo, então os deltas deste lote não são publicados.
			state.drain(false);
			store.commitReset(roomId, state, ackIds);
		}
		else {
			store.commit(roomId, state, state.drain(positionsDue()), ackIds);
		}
		batchDuration.record(System.nanoTime() - started, TimeUnit.NANOSECONDS);
		processed.increment(records.size());
		return records.size();
	}

	private boolean isSeek(IncomingEvent event) {
		return SEEK.equals(event.type()) && event.epoch() > state.epoch() && !state.seen(event.streamId())
				&& history != null;
	}

	static final String SEEK = "SEEK";

	/**
	 * SEEK por reprocessamento: estado novo na época do marcador, reconstruído com o histórico do
	 * banco até o destino. Não passa pelo Redis: são dezenas de milhares de eventos.
	 */
	private void rebuild(IncomingEvent seek) {
		long started = System.nanoTime();
		Instant from = Instant.parse(seek.text("from"));
		List<IncomingEvent> events = history.until(sessionKey, from, seek.ts())
			.stream()
			.map(e -> new IncomingEvent(null, seek.epoch(), e.type(), e.driverNumber(), e.ts(), payload(e.payload())))
			.toList();
		long loaded = System.nanoTime();
		RaceState fresh = newState();
		fresh.restore(state.seq(), seek.streamId(), seek.epoch());
		fresh.rebuild(events, seek.ts());
		state = fresh;
		log.info("SEEK para {}: {} eventos, leitura {} ms, reconstrução {} ms", seek.ts(), events.size(),
				(loaded - started) / 1_000_000, (System.nanoTime() - loaded) / 1_000_000);
	}

	private RaceState newState() {
		RaceState fresh = new RaceState(properties.paceWindow(), properties.fuelEffectPerLap());
		fresh.raceDistance(raceDistance);
		return fresh;
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> payload(String text) {
		return text == null ? Map.of() : json.readValue(text, Map.class);
	}

	/**
	 * Agrupamento das posições: no máximo um POSITIONS a cada {@code positionsInterval} de tempo real,
	 * com todas as amostras do período. O resto do estado continua saindo a cada lote. As amostras
	 * pendentes só existem em memória: se o processo cair, perdem-se no máximo 250 ms de posições,
	 * que não fazem parte do snapshot.
	 */
	private boolean positionsDue() {
		long now = System.nanoTime();
		if (lastPositionsFlush == null || now - lastPositionsFlush >= properties.positionsInterval().toNanos()) {
			lastPositionsFlush = now;
			return true;
		}
		return false;
	}

	/** Sem eventos novos (ex.: sala pausada), envia as amostras que ficaram para trás. */
	void flushPositionsIfDue() {
		if (state.hasPendingPositions() && positionsDue()) {
			store.commit(roomId, state, state.drain(true), List.of());
		}
	}

	/**
	 * Preparação ao iniciar: garante o consumer group, continua a numeração do estado gravado e
	 * processa as mensagens que ficaram pendentes de uma execução anterior.
	 */
	void recover() {
		createGroup();
		restoreMeta();
		while (processNext(ReadOffset.from("0")) > 0) {
			// esvazia as pendentes antes de ler as novas
		}
	}

	void createGroup() {
		byte[] key = eventsKey.getBytes(StandardCharsets.UTF_8);
		try {
			redis.execute((RedisCallback<Object>) connection -> {
				// MKSTREAM: cria o stream vazio se o replay ainda não publicou nada.
				connection.streamCommands().xGroupCreate(key, RedisKeys.PROCESSORS_GROUP, ReadOffset.from("0"), true);
				return null;
			});
		}
		catch (RedisSystemException e) {
			if (!String.valueOf(e.getMostSpecificCause().getMessage()).contains("BUSYGROUP")) {
				throw e;
			}
		}
	}

	@SuppressWarnings("unchecked")
	private void restoreMeta() {
		store.readMeta(roomId).ifPresent(meta -> {
			state.restore(((Number) meta.getOrDefault("seq", 0)).longValue(),
					meta.get("lastEventId") == null ? null : StreamId.parse((String) meta.get("lastEventId")),
					((Number) meta.getOrDefault("epoch", 0)).longValue());
			if (meta.get("feed") instanceof List<?> saved) {
				state.restoreFeed(saved.stream().map(m -> (Map<String, Object>) m).toList());
			}
		});
	}

	@SuppressWarnings("unchecked")
	private IncomingEvent parse(MapRecord<String, Object, Object> record) {
		Map<String, Object> event = json.readValue((String) record.getValue().get("event"), Map.class);
		Object payload = event.get("payload");
		return new IncomingEvent(StreamId.parse(record.getId().getValue()), ((Number) event.get("epoch")).longValue(),
				(String) event.get("type"), (Integer) event.get("driverNumber"), Instant.parse((String) event.get("ts")),
				payload instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of());
	}

}
