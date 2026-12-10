package dev.arthur.pitwall.processing;

import java.time.Instant;
import java.util.Map;

/**
 * Evento bruto lido do stream {@code pitwall:events:{roomId}}.
 *
 * @param streamId ID do registro no Redis ({@code <ms>-<seq>}), crescente dentro do stream
 */
record IncomingEvent(StreamId streamId, long epoch, String type, Integer driverNumber, Instant ts,
		Map<String, Object> payload) {

	Double decimal(String field) {
		return payload.get(field) instanceof Number n ? n.doubleValue() : null;
	}

	Integer integer(String field) {
		return payload.get(field) instanceof Number n ? n.intValue() : null;
	}

	String text(String field) {
		return payload.get(field) instanceof String s ? s : null;
	}

	boolean flag(String field) {
		return Boolean.TRUE.equals(payload.get(field));
	}

}
