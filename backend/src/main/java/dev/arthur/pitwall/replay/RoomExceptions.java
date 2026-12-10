package dev.arthur.pitwall.replay;

import java.util.UUID;

/**
 * Erros de regra das salas de replay, cada um mapeado para um status HTTP na API.
 */
public final class RoomExceptions {

	private RoomExceptions() {
	}

	public static final class RoomNotFound extends RuntimeException {

		public RoomNotFound(UUID id) {
			super("Sala " + id + " não encontrada");
		}

	}

	public static final class SessionNotAvailable extends RuntimeException {

		public SessionNotAvailable(int sessionKey, boolean exists) {
			super(exists ? "Sessão " + sessionKey + " ainda não foi importada por completo"
					: "Sessão " + sessionKey + " não existe no banco; importe-a primeiro");
		}

	}

	public static final class InvalidCommand extends RuntimeException {

		public InvalidCommand(String message) {
			super(message);
		}

	}

	public static final class TooManyRooms extends RuntimeException {

		public TooManyRooms(int max) {
			super("Limite de " + max + " salas simultâneas atingido; tente mais tarde");
		}

	}

}
