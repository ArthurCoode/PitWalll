package dev.arthur.pitwall.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import dev.arthur.pitwall.IntegrationTest;
import dev.arthur.pitwall.ingestion.FakeOpenF1Api;
import dev.arthur.pitwall.ingestion.ImportJobRepository;
import dev.arthur.pitwall.ingestion.IngestionRepository;
import dev.arthur.pitwall.ingestion.SessionImporter;
import dev.arthur.pitwall.replay.RoomService;
import tools.jackson.databind.json.JsonMapper;

/**
 * Gateway ponta a ponta: replay real (dados do fake), processamento real, Redis real e um cliente
 * WebSocket de verdade.
 */
@IntegrationTest
class RoomSocketIntegrationTest {

	private static final int SESSION = 4003;

	@Value("${local.server.port}")
	int port;

	@Autowired
	RoomService rooms;

	@Autowired
	SessionImporter importer;

	@Autowired
	ImportJobRepository jobs;

	@Autowired
	IngestionRepository data;

	@Autowired
	FakeOpenF1Api api;

	@Autowired
	JsonMapper json;

	/** Cliente de teste que guarda as mensagens numa fila. */
	static final class Recorder extends TextWebSocketHandler {

		final BlockingQueue<Map<String, Object>> messages = new LinkedBlockingQueue<>();

		final CompletableFuture<CloseStatus> closed = new CompletableFuture<>();

		private final JsonMapper json;

		Recorder(JsonMapper json) {
			this.json = json;
		}

		@Override
		@SuppressWarnings("unchecked")
		protected void handleTextMessage(WebSocketSession session, TextMessage message) {
			messages.add(json.readValue(message.getPayload(), Map.class));
		}

		@Override
		public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
			closed.complete(status);
		}

		Map<String, Object> next(Predicate<Map<String, Object>> filter) throws InterruptedException {
			long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
			while (System.nanoTime() < deadline) {
				Map<String, Object> m = messages.poll(200, TimeUnit.MILLISECONDS);
				if (m != null && filter.test(m)) {
					return m;
				}
			}
			throw new AssertionError("Mensagem esperada não chegou");
		}

	}

	@Test
	void snapshotThenContiguousDeltasAndCommands() throws Exception {
		importSession();
		UUID room = rooms.create(SESSION, 10).id();
		Recorder recorder = new Recorder(json);
		WebSocketSession session = connect(room, recorder, "http://localhost:3001");

		Map<String, Object> snapshot = recorder.messages.poll(5, TimeUnit.SECONDS);
		assertThat(snapshot).containsEntry("kind", "SNAPSHOT");
		assertThat(recorder.messages.poll(5, TimeUnit.SECONDS)).containsEntry("kind", "REPLAY_STATUS")
			.containsEntry("playing", false);

		session.sendMessage(new TextMessage("{\"cmd\": \"PLAY\"}"));
		recorder.next(m -> "REPLAY_STATUS".equals(m.get("kind")) && Boolean.TRUE.equals(m.get("playing")));

		// Os deltas chegam em ordem, sem buraco e sem repetir o que o snapshot já continha.
		long expected = ((Number) snapshot.get("seq")).longValue() + 1;
		List<Long> seqs = new ArrayList<>();
		while (seqs.size() < 5) {
			Map<String, Object> m = recorder.next(x -> x.containsKey("seq"));
			seqs.add(((Number) m.get("seq")).longValue());
		}
		assertThat(seqs).containsExactly(expected, expected + 1, expected + 2, expected + 3, expected + 4);

		session.sendMessage(new TextMessage("{\"cmd\": \"SPEED\", \"value\": 7}"));
		assertThat(recorder.next(m -> "ERROR".equals(m.get("kind")))).containsKey("message");
		session.sendMessage(new TextMessage("não é json"));
		recorder.next(m -> "ERROR".equals(m.get("kind")));

		session.sendMessage(new TextMessage("{\"cmd\": \"RESYNC\"}"));
		Map<String, Object> resync = recorder.next(m -> "SNAPSHOT".equals(m.get("kind")));
		assertThat(((Number) resync.get("seq")).longValue()).isGreaterThanOrEqualTo(expected + 4);

		rooms.close(room);
		assertThat(recorder.closed.get(5, TimeUnit.SECONDS).getCode()).isEqualTo(4410);
	}

	@Test
	void unknownRoomIsClosedWith4404() throws Exception {
		Recorder recorder = new Recorder(json);
		connect(UUID.randomUUID(), recorder, "http://localhost:3001");

		assertThat(recorder.closed.get(5, TimeUnit.SECONDS).getCode()).isEqualTo(4404);
	}

	@Test
	void foreignOriginIsRejected() {
		assertThatThrownBy(() -> connect(UUID.randomUUID(), new Recorder(json), "https://evil.example"))
			.isInstanceOf(Exception.class);
	}

	private WebSocketSession connect(UUID room, Recorder recorder, String origin) throws Exception {
		WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
		headers.setOrigin(origin);
		return new StandardWebSocketClient()
			.execute(recorder, headers, URI.create("ws://localhost:" + port + "/ws/rooms/" + room))
			.get(5, TimeUnit.SECONDS);
	}

	private void importSession() {
		if (rooms.list().stream().noneMatch(r -> r.sessionKey() == SESSION)) {
			data.upsertSession(api.session(SESSION).orElseThrow());
			importer.run(jobs.create(SESSION));
		}
	}

}
