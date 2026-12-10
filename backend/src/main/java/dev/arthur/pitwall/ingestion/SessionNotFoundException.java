package dev.arthur.pitwall.ingestion;

public class SessionNotFoundException extends RuntimeException {

	public SessionNotFoundException(int sessionKey) {
		super("Sessão " + sessionKey + " não existe na OpenF1");
	}

}
