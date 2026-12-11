package dev.arthur.pitwall.realtime;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import dev.arthur.pitwall.processing.RaceStateStore;
import dev.arthur.pitwall.replay.RoomService;
import dev.arthur.pitwall.shared.PitwallMetrics;
import dev.arthur.pitwall.shared.RoomLifecycle;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PreDestroy;
import tools.jackson.databind.json.JsonMapper;

/**
 * Liga os navegadores às salas: um {@link RoomChannel} por sala com clientes, criado na primeira
 * conexão e parado quando a última sai.
 */
@Component
class RoomHub {

	private final Map<UUID, RoomChannel> channels = new HashMap<>();

	private final StringRedisTemplate redis;

	private final JsonMapper json;

	private final RoomService rooms;

	private final RaceStateStore raceState;

	private final RealtimeProperties properties;

	RoomHub(StringRedisTemplate redis, JsonMapper json, RoomService rooms, RaceStateStore raceState,
			RealtimeProperties properties, MeterRegistry metrics) {
		Gauge.builder(PitwallMetrics.WS_CONNECTIONS, this, RoomHub::connections).register(metrics);
		this.redis = redis;
		this.json = json;
		this.rooms = rooms;
		this.raceState = raceState;
		this.properties = properties;
	}

	/** Registra o cliente (guardando deltas), depois envia snapshot e status. A ordem importa. */
	void join(UUID roomId, RoomClient client) {
		synchronized (this) {
			channels.computeIfAbsent(roomId, id -> {
				RoomChannel channel = new RoomChannel(id, redis, json, rooms, properties);
				channel.start();
				return channel;
			}).add(client);
		}
		sendSnapshot(roomId, client);
		client.control(json.writeValueAsString(Messages.status(rooms.status(roomId))));
	}

	/** O cliente percebeu um buraco no {@code seq} (ou reconectou) e pediu um snapshot novo. */
	void resync(UUID roomId, RoomClient client) {
		client.awaitSnapshot();
		sendSnapshot(roomId, client);
	}

	void leave(UUID roomId, RoomClient client) {
		RoomChannel idle = null;
		synchronized (this) {
			RoomChannel channel = channels.get(roomId);
			if (channel == null) {
				return;
			}
			channel.remove(client);
			if (channel.isEmpty()) {
				channels.remove(roomId);
				idle = channel;
			}
		}
		if (idle != null) {
			idle.stop();
		}
	}

	/** Depois de um comando, todos os clientes da sala veem o novo status na hora. */
	void broadcastStatus(UUID roomId) {
		RoomChannel channel;
		synchronized (this) {
			channel = channels.get(roomId);
		}
		if (channel != null) {
			channel.broadcastStatus();
		}
	}

	/** Navegadores conectados, somando todas as salas. */
	synchronized int connections() {
		return channels.values().stream().mapToInt(RoomChannel::size).sum();
	}

	synchronized int connectedRooms() {
		return channels.size();
	}

	@EventListener
	void onRoomClosed(RoomLifecycle.RoomClosed event) {
		RoomChannel channel;
		synchronized (this) {
			channel = channels.remove(event.roomId());
		}
		if (channel != null) {
			channel.stop();
			channel.closeClients(RoomChannel.ROOM_CLOSED);
		}
	}

	@PreDestroy
	void stopAll() {
		List<RoomChannel> all;
		synchronized (this) {
			all = new ArrayList<>(channels.values());
			channels.clear();
		}
		all.forEach(c -> {
			c.stop();
			c.closeClients(org.springframework.web.socket.CloseStatus.GOING_AWAY);
		});
	}

	private void sendSnapshot(UUID roomId, RoomClient client) {
		Map<String, Object> snapshot = raceState.snapshot(roomId).orElseGet(Messages::emptySnapshot);
		client.snapshot(((Number) snapshot.get("seq")).longValue(), json.writeValueAsString(snapshot));
	}

}
