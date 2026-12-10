package dev.arthur.pitwall.shared;

import java.util.List;
import java.util.UUID;

/**
 * Nomes das chaves do Redis, num lugar só.
 */
public final class RedisKeys {

	public static final String EVENTS_PREFIX = "pitwall:events:";

	public static final String UPDATES_PREFIX = "pitwall:updates:";

	public static final String STATE_PREFIX = "pitwall:state:";

	/** Todos os prefixos de chaves que pertencem a uma sala. */
	public static final List<String> ROOM_PREFIXES = List.of(EVENTS_PREFIX, UPDATES_PREFIX, STATE_PREFIX);

	/** Consumer group dos processadores no stream de eventos. */
	public static final String PROCESSORS_GROUP = "processors";

	private RedisKeys() {
	}

	/** Stream com os eventos brutos que o motor de replay publica para uma sala. */
	public static String events(UUID roomId) {
		return EVENTS_PREFIX + roomId;
	}

	/** Stream com as atualizações compactas para os clientes (deltas, posições, direção de prova). */
	public static String updates(UUID roomId) {
		return UPDATES_PREFIX + roomId;
	}

	/** Hash com o estado atual da corrida na sala. */
	public static String state(UUID roomId) {
		return STATE_PREFIX + roomId;
	}

}
