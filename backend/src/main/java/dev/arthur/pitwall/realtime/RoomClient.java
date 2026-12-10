package dev.arthur.pitwall.realtime;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

/**
 * Um navegador conectado a uma sala.
 *
 * <p><b>Snapshot antes dos deltas, sem buraco e sem duplicata.</b> Enquanto o snapshot não foi
 * enviado, os deltas que chegam ficam guardados. Ao enviar o snapshot (tirado no {@code seq} S),
 * só os deltas guardados com {@code seq > S} saem; os outros já estão contidos nele. Como o cliente
 * é registrado <i>antes</i> de o snapshot ser lido, todo delta gravado depois da leitura passa por
 * aqui; e os gravados antes têm {@code seq <= S}. Mensagens de controle também esperam o snapshot,
 * mas saem todas (não têm {@code seq}).
 */
final class RoomClient {

	private static final Logger log = LoggerFactory.getLogger(RoomClient.class);

	private static final long AWAITING_SNAPSHOT = -1;

	/** Mensagem guardada enquanto o snapshot não sai; {@code seq} nulo = controle. */
	private record Held(Long seq, String text) {
	}

	private final WebSocketSession session;

	private long snapshotSeq = AWAITING_SNAPSHOT;

	private final List<Held> pending = new ArrayList<>();

	RoomClient(WebSocketSession session) {
		this.session = session;
	}

	/** Delta do stream de atualizações (tem {@code seq}). */
	synchronized void deliver(long seq, String text) {
		if (snapshotSeq == AWAITING_SNAPSHOT) {
			pending.add(new Held(seq, text));
		}
		else if (seq > snapshotSeq) {
			send(text);
		}
	}

	/** Volta a guardar os deltas até o próximo snapshot (pedido de RESYNC). */
	synchronized void awaitSnapshot() {
		snapshotSeq = AWAITING_SNAPSHOT;
		pending.clear();
	}

	synchronized void snapshot(long seq, String text) {
		send(text);
		snapshotSeq = seq;
		for (Held held : pending) {
			if (held.seq() == null || held.seq() > seq) {
				send(held.text());
			}
		}
		pending.clear();
	}

	/**
	 * Mensagem de controle, sem {@code seq} (status do replay, erro). Antes do snapshot também fica
	 * guardada: o contrato garante que a primeira mensagem de toda conexão é o {@code SNAPSHOT}.
	 */
	synchronized void control(String text) {
		if (snapshotSeq == AWAITING_SNAPSHOT) {
			pending.add(new Held(null, text));
		}
		else {
			send(text);
		}
	}

	void close(CloseStatus status) {
		try {
			session.close(status);
		}
		catch (IOException e) {
			log.debug("Falha ao fechar a conexão {}", session.getId(), e);
		}
	}

	String id() {
		return session.getId();
	}

	private void send(String text) {
		if (!session.isOpen()) {
			return;
		}
		try {
			session.sendMessage(new TextMessage(text));
		}
		catch (IOException | RuntimeException e) {
			// Cliente lento demais (limite de tempo ou de buffer) ou conexão caída: desconecta.
			// O navegador reconecta e recebe um snapshot novo.
			log.debug("Desconectando o cliente {}: {}", session.getId(), e.getMessage());
			close(CloseStatus.SESSION_NOT_RELIABLE);
		}
	}

}
