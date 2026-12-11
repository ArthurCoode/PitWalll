package dev.arthur.pitwall.processing;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import dev.arthur.pitwall.shared.RedisKeys;
import tools.jackson.databind.json.JsonMapper;

/**
 * Estado da corrida e atualizações no Redis.
 *
 * <p>Hash {@code pitwall:state:{roomId}}: campo {@code meta} (época, seq, último evento aplicado,
 * tempo virtual, status da pista, clima) e um campo {@code driver:{n}} por piloto, cada um em JSON.
 *
 * <p><b>Atomicidade:</b> {@link #commit} grava o estado, publica as atualizações e confirma (XACK) os
 * eventos numa única transação MULTI/EXEC. Ou tudo acontece, ou nada: se o processo cair antes do
 * EXEC, os eventos continuam pendentes e são reprocessados; se cair depois, já está tudo gravado.
 * Nunca fica "estado gravado, mas evento sem ACK" (que geraria aplicação dupla) nem o contrário.
 */
@Component
public class RaceStateStore {

	static final String META = "meta";

	static final String DRIVER_PREFIX = "driver:";

	public static final String UPDATE_FIELD = "update";

	private final StringRedisTemplate redis;

	private final JsonMapper json;

	private final long updatesMaxLength;

	RaceStateStore(StringRedisTemplate redis, JsonMapper json, ProcessingProperties properties) {
		this.redis = redis;
		this.json = json;
		this.updatesMaxLength = properties.updatesMaxLength();
	}

	void commit(UUID roomId, RaceState state, RaceState.Batch batch, List<String> ackIds) {
		Map<String, String> fields = new LinkedHashMap<>();
		fields.put(META, json.writeValueAsString(state.meta()));
		batch.changedDrivers().forEach((n, view) -> fields.put(DRIVER_PREFIX + n, json.writeValueAsString(view)));
		List<String> updates = batch.messages().stream().map(json::writeValueAsString).toList();
		String stateKey = RedisKeys.state(roomId);
		String updatesKey = RedisKeys.updates(roomId);
		String eventsKey = RedisKeys.events(roomId);

		redis.execute(new SessionCallback<List<Object>>() {

			@Override
			@SuppressWarnings({ "unchecked", "rawtypes" })
			public List<Object> execute(RedisOperations operations) throws DataAccessException {
				RedisOperations<String, String> ops = operations;
				ops.multi();
				ops.opsForHash().putAll(stateKey, fields);
				for (String update : updates) {
					ops.opsForStream().add(StreamRecords.newRecord().in(updatesKey).ofMap(Map.of(UPDATE_FIELD, update)));
				}
				if (!updates.isEmpty()) {
					ops.opsForStream().trim(updatesKey, updatesMaxLength, true);
				}
				if (!ackIds.isEmpty()) {
					ops.opsForStream()
						.acknowledge(eventsKey, RedisKeys.PROCESSORS_GROUP,
								ackIds.stream().map(RecordId::of).toArray(RecordId[]::new));
				}
				return ops.exec();
			}

		});
	}

	/**
	 * Depois de um SEEK: substitui o hash inteiro pelo estado reconstruído e publica um
	 * {@code SNAPSHOT} no stream de atualizações, tudo na mesma transação. Os navegadores recebem o
	 * snapshot como qualquer mensagem e trocam o estado de uma vez.
	 */
	void commitReset(UUID roomId, RaceState state, List<String> ackIds) {
		Map<String, String> fields = new LinkedHashMap<>();
		Map<String, Object> meta = state.meta();
		List<Map<String, Object>> drivers = state.views();
		drivers.forEach(view -> fields.put(DRIVER_PREFIX + view.get("driverNumber"), json.writeValueAsString(view)));
		meta.put("seq", state.nextSeq());
		fields.put(META, json.writeValueAsString(meta));
		String snapshot = json.writeValueAsString(snapshot(meta, new ArrayList<>(drivers)));
		String stateKey = RedisKeys.state(roomId);
		String updatesKey = RedisKeys.updates(roomId);
		String eventsKey = RedisKeys.events(roomId);

		redis.execute(new SessionCallback<List<Object>>() {

			@Override
			@SuppressWarnings({ "unchecked", "rawtypes" })
			public List<Object> execute(RedisOperations operations) throws DataAccessException {
				RedisOperations<String, String> ops = operations;
				ops.multi();
				ops.delete(stateKey);
				ops.opsForHash().putAll(stateKey, fields);
				ops.opsForStream().add(StreamRecords.newRecord().in(updatesKey).ofMap(Map.of(UPDATE_FIELD, snapshot)));
				ops.opsForStream().trim(updatesKey, updatesMaxLength, true);
				if (!ackIds.isEmpty()) {
					ops.opsForStream()
						.acknowledge(eventsKey, RedisKeys.PROCESSORS_GROUP,
								ackIds.stream().map(RecordId::of).toArray(RecordId[]::new));
				}
				return ops.exec();
			}

		});
	}

	/** Metadados gravados, para o consumidor continuar a numeração ao reiniciar. */
	@SuppressWarnings("unchecked")
	Optional<Map<String, Object>> readMeta(UUID roomId) {
		Object meta = redis.opsForHash().get(RedisKeys.state(roomId), META);
		return meta == null ? Optional.empty() : Optional.of(json.readValue((String) meta, Map.class));
	}

	/**
	 * Snapshot completo do estado, no formato da mensagem {@code SNAPSHOT} do contrato.
	 * Os pilotos vêm ordenados por posição (sem posição no fim).
	 */
	@SuppressWarnings("unchecked")
	public Optional<Map<String, Object>> snapshot(UUID roomId) {
		Map<Object, Object> hash = redis.opsForHash().entries(RedisKeys.state(roomId));
		if (hash.isEmpty()) {
			return Optional.empty();
		}
		Map<String, Object> meta = json.readValue((String) hash.get(META), Map.class);
		List<Map<String, Object>> drivers = new ArrayList<>();
		hash.forEach((field, value) -> {
			if (((String) field).startsWith(DRIVER_PREFIX)) {
				drivers.add(json.readValue((String) value, Map.class));
			}
		});
		return Optional.of(snapshot(meta, drivers));
	}

	private static Map<String, Object> snapshot(Map<String, Object> meta, List<Map<String, Object>> drivers) {
		drivers.sort(Comparator.comparing(d -> (Integer) d.get("position"),
				Comparator.nullsLast(Comparator.naturalOrder())));

		Map<String, Object> race = new LinkedHashMap<>();
		race.put("trackStatus", meta.get("trackStatus"));
		race.put("weather", meta.get("weather"));

		Map<String, Object> snapshot = new LinkedHashMap<>();
		snapshot.put("v", 1);
		snapshot.put("epoch", meta.get("epoch"));
		snapshot.put("seq", meta.get("seq"));
		snapshot.put("kind", "SNAPSHOT");
		snapshot.put("virtualTime", meta.get("virtualTime"));
		snapshot.put("race", race);
		snapshot.put("drivers", drivers);
		snapshot.put("feed", meta.getOrDefault("feed", List.of()));
		return snapshot;
	}

	void delete(UUID roomId) {
		redis.delete(List.of(RedisKeys.state(roomId), RedisKeys.updates(roomId)));
	}

}
