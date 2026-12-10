package dev.arthur.pitwall.shared;

import java.util.UUID;

/**
 * Nomes das chaves do Redis, num lugar só.
 */
public final class RedisKeys {

	public static final String EVENTS_PREFIX = "pitwall:events:";

	private RedisKeys() {
	}

	/** Stream com os eventos brutos que o motor de replay publica para uma sala. */
	public static String events(UUID roomId) {
		return EVENTS_PREFIX + roomId;
	}

}
