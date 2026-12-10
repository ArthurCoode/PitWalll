package dev.arthur.pitwall.api;

abstract sealed class AdminAccessException extends RuntimeException {

	AdminAccessException(String message) {
		super(message);
	}

	static final class Disabled extends AdminAccessException {

		Disabled() {
			super("Rotas de admin desabilitadas: defina PITWALL_ADMIN_TOKEN");
		}

	}

	static final class InvalidToken extends AdminAccessException {

		InvalidToken() {
			super("Token de admin ausente ou inválido");
		}

	}

}
