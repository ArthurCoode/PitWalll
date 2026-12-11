package dev.arthur.pitwall.realtime;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.Limit;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.socket.CloseStatus;

import dev.arthur.pitwall.processing.RaceStateStore;
import dev.arthur.pitwall.replay.RoomExceptions;
import dev.arthur.pitwall.replay.RoomService;
import dev.arthur.pitwall.shared.RedisKeys;
import tools.jackson.databind.json.JsonMapper;

/**
 * Leitor do stream {@code pitwall:updates:{roomId}} de uma sala, enquanto ela tiver clientes.
 *
 * <p>Uma única leitura do Redis por sala e por instância, repassada a todos os navegadores. Usa
 * {@code XREAD} simples (sem consumer group): aqui cada instância precisa de <i>todas</i> as
 * atualizações, e nada precisa de ACK. Também envia o status do replay periodicamente, o que
 * cobre comandos vindos do REST.
 */
final class RoomChannel {

	private static final Logger log = LoggerFactory.getLogger(RoomChannel.class);

	static final CloseStatus ROOM_CLOSED = new CloseStatus(4410, "Sala encerrada");

	private final UUID roomId;

	private final String updatesKey;

	private final Set<RoomClient> clients = ConcurrentHashMap.newKeySet();

	private final StringRedisTemplate redis;

	private final JsonMapper json;

	private final RoomService rooms;

	private final RealtimeProperties properties;

	private String lastId;

	private Thread thread;

	RoomChannel(UUID roomId, StringRedisTemplate redis, JsonMapper json, RoomService rooms,
			RealtimeProperties properties) {
		this.roomId = roomId;
		this.updatesKey = RedisKeys.updates(roomId);
		this.redis = redis;
		this.json = json;
		this.rooms = rooms;
		this.properties = properties;
	}

	/**
	 * Fixa o ponto de partida (última atualização existente) <b>antes</b> de retornar: quem entrar
	 * em seguida lê o snapshot depois disso, então nenhuma atualização fica entre os dois.
	 */
	void start() {
		List<MapRecord<String, Object, Object>> last = redis.opsForStream()
			.reverseRange(updatesKey, Range.unbounded(), Limit.limit().count(1));
		lastId = last == null || last.isEmpty() ? "0-0" : last.getFirst().getId().getValue();
		thread = Thread.ofVirtual().name("realtime-room-" + roomId).start(this::run);
	}

	void add(RoomClient client) {
		clients.add(client);
	}

	void remove(RoomClient client) {
		clients.remove(client);
	}

	int size() {
		return clients.size();
	}

	boolean isEmpty() {
		return clients.isEmpty();
	}

	void stop() {
		if (thread == null) {
			return;
		}
		thread.interrupt();
		try {
			thread.join(Duration.ofSeconds(2));
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	void closeClients(CloseStatus status) {
		clients.forEach(c -> c.close(status));
	}

	void broadcastStatus() {
		String message = json.writeValueAsString(Messages.status(rooms.status(roomId)));
		clients.forEach(c -> c.control(message));
	}

	private void run() {
		MDC.put("roomId", roomId.toString());
		long nextStatus = 0;
		while (!Thread.currentThread().isInterrupted()) {
			try {
				int relayed = relayUpdates();
				if (System.nanoTime() >= nextStatus) {
					broadcastStatus();
					nextStatus = System.nanoTime() + properties.statusInterval().toNanos();
				}
				if (relayed == 0) {
					Thread.sleep(properties.pollInterval());
				}
			}
			catch (InterruptedException e) {
				return;
			}
			catch (RoomExceptions.RoomNotFound e) {
				// A sala foi encerrada (o evento RoomClosed normalmente chega antes).
				closeClients(ROOM_CLOSED);
				return;
			}
			catch (RuntimeException e) {
				log.warn("Falha ao repassar atualizações da sala {}", roomId, e);
				try {
					Thread.sleep(properties.pollInterval().multipliedBy(10));
				}
				catch (InterruptedException ie) {
					return;
				}
			}
		}
	}

	int relayUpdates() {
		List<MapRecord<String, Object, Object>> records = redis.opsForStream()
			.read(StreamReadOptions.empty().count(properties.batchSize()),
					StreamOffset.create(updatesKey, ReadOffset.from(lastId)));
		if (records == null) {
			return 0;
		}
		for (MapRecord<String, Object, Object> record : records) {
			String text = (String) record.getValue().get(RaceStateStore.UPDATE_FIELD);
			long seq = json.readTree(text).path("seq").asLong();
			clients.forEach(c -> c.deliver(seq, text));
			lastId = record.getId().getValue();
		}
		return records.size();
	}

}
