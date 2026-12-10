package dev.arthur.pitwall.realtime;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import dev.arthur.pitwall.replay.ReplayRoom;

/** Mensagens de controle do contrato (docs/plano.md, seção 5), sem {@code seq}. */
final class Messages {

	private Messages() {
	}

	static Map<String, Object> status(ReplayRoom.Status status) {
		Map<String, Object> message = new LinkedHashMap<>();
		message.put("v", 1);
		message.put("kind", "REPLAY_STATUS");
		message.put("epoch", status.epoch());
		message.put("roomId", status.id());
		message.put("sessionKey", status.sessionKey());
		message.put("playing", status.playing());
		message.put("speed", status.speed());
		message.put("virtualTime", status.virtualTime());
		message.put("finished", status.finished());
		return message;
	}

	static Map<String, Object> error(String text) {
		return Map.of("v", 1, "kind", "ERROR", "message", text);
	}

	/** Snapshot de uma sala que ainda não processou nenhum evento. */
	static Map<String, Object> emptySnapshot() {
		Map<String, Object> race = new LinkedHashMap<>();
		race.put("trackStatus", null);
		race.put("weather", null);
		Map<String, Object> snapshot = new LinkedHashMap<>();
		snapshot.put("v", 1);
		snapshot.put("epoch", 0);
		snapshot.put("seq", 0);
		snapshot.put("kind", "SNAPSHOT");
		snapshot.put("virtualTime", null);
		snapshot.put("race", race);
		snapshot.put("drivers", List.of());
		return snapshot;
	}

}
