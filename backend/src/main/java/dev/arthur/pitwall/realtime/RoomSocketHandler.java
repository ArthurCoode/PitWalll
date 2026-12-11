package dev.arthur.pitwall.realtime;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator.OverflowStrategy;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import dev.arthur.pitwall.replay.InvalidSpeedException;
import dev.arthur.pitwall.replay.RoomExceptions;
import dev.arthur.pitwall.replay.RoomService;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * WebSocket puro em {@code /ws/rooms/{roomId}}. Protocolo: docs/plano.md, seção 5.
 *
 * <p>Ao conectar: {@code SNAPSHOT}, {@code REPLAY_STATUS} e depois os deltas. O cliente envia os
 * comandos do contrato ({@code PLAY}, {@code PAUSE}, {@code SPEED}) e {@code RESYNC} para pedir um
 * snapshot novo.
 */
@Component
class RoomSocketHandler extends TextWebSocketHandler {

	static final CloseStatus ROOM_NOT_FOUND = new CloseStatus(4404, "Sala não encontrada");

	private static final String CLIENT = "pitwall.client";

	private static final String ROOM = "pitwall.room";

	private final RoomHub hub;

	private final RoomService rooms;

	private final JsonMapper json;

	private final RealtimeProperties properties;

	RoomSocketHandler(RoomHub hub, RoomService rooms, JsonMapper json, RealtimeProperties properties) {
		this.hub = hub;
		this.rooms = rooms;
		this.json = json;
		this.properties = properties;
	}

	@Override
	public void afterConnectionEstablished(WebSocketSession session) throws Exception {
		UUID roomId = roomId(session);
		if (roomId == null || !exists(roomId)) {
			session.close(ROOM_NOT_FOUND);
			return;
		}
		RoomClient client = new RoomClient(new ConcurrentWebSocketSessionDecorator(session,
				(int) properties.sendTimeLimit().toMillis(), (int) properties.sendBufferLimit().toBytes(),
				OverflowStrategy.TERMINATE));
		session.getAttributes().put(CLIENT, client);
		session.getAttributes().put(ROOM, roomId);
		hub.join(roomId, client);
	}

	@Override
	protected void handleTextMessage(WebSocketSession session, TextMessage message) {
		RoomClient client = (RoomClient) session.getAttributes().get(CLIENT);
		UUID roomId = (UUID) session.getAttributes().get(ROOM);
		if (client == null) {
			return;
		}
		try {
			JsonNode command = json.readTree(message.getPayload());
			String cmd = command.path("cmd").asString("");
			if ("RESYNC".equals(cmd)) {
				hub.resync(roomId, client);
				return;
			}
			JsonNode value = command.path("value");
			JsonNode lap = command.path("lap");
			JsonNode at = command.path("at");
			rooms.execute(roomId, new RoomService.Command(cmd, value.isNumber() ? value.asInt() : null,
					lap.isNumber() ? lap.asInt() : null, at.isString() ? parseInstant(at.asString()) : null));
			hub.broadcastStatus(roomId);
		}
		catch (JacksonException e) {
			client.control(json.writeValueAsString(Messages.error("Mensagem inválida: JSON esperado")));
		}
		catch (RoomExceptions.InvalidCommand | InvalidSpeedException e) {
			client.control(json.writeValueAsString(Messages.error(e.getMessage())));
		}
		catch (RoomExceptions.RoomNotFound e) {
			client.close(RoomChannel.ROOM_CLOSED);
		}
	}

	private static Instant parseInstant(String text) {
		try {
			return Instant.parse(text);
		}
		catch (DateTimeParseException e) {
			throw new RoomExceptions.InvalidCommand("Instante inválido: " + text);
		}
	}

	@Override
	public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
		RoomClient client = (RoomClient) session.getAttributes().get(CLIENT);
		if (client != null) {
			hub.leave((UUID) session.getAttributes().get(ROOM), client);
		}
	}

	private boolean exists(UUID roomId) {
		try {
			rooms.status(roomId);
			return true;
		}
		catch (RoomExceptions.RoomNotFound e) {
			return false;
		}
	}

	private static UUID roomId(WebSocketSession session) {
		if (session.getUri() == null) {
			return null;
		}
		String path = session.getUri().getPath();
		try {
			return UUID.fromString(path.substring(path.lastIndexOf('/') + 1));
		}
		catch (IllegalArgumentException e) {
			return null;
		}
	}

}
