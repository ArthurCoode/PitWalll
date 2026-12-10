package dev.arthur.pitwall.replay;

import java.util.List;
import java.util.UUID;

/**
 * Destino dos eventos de uma sala. A implementação de produção grava num Redis Stream.
 */
public interface EventPublisher {

	void publish(UUID roomId, List<ReplayEvent> events);

	/** Apaga tudo o que foi publicado para a sala. */
	void discard(UUID roomId);

}
