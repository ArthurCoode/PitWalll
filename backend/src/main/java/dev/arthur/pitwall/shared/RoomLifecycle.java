package dev.arthur.pitwall.shared;

import java.util.UUID;

/**
 * Eventos do ciclo de vida das salas, publicados pelo replay e ouvidos pelo processamento.
 *
 * <p>São eventos da aplicação (em memória), não do Redis: avisam "uma sala nova existe" para o
 * processamento começar a consumir o stream dela. Se os módulos virarem serviços separados, viram
 * mensagens num stream de controle.
 */
public final class RoomLifecycle {

	private RoomLifecycle() {
	}

	public record RoomOpened(UUID roomId, int sessionKey) {
	}

	/** Publicado antes de a sala parar, para os consumidores encerrarem primeiro. */
	public record RoomClosed(UUID roomId) {
	}

}
