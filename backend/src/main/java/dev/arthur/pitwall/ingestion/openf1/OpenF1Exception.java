package dev.arthur.pitwall.ingestion.openf1;

/**
 * Falha definitiva ao falar com a OpenF1: erro não recuperável ou tentativas esgotadas.
 */
public class OpenF1Exception extends RuntimeException {

	public OpenF1Exception(String message, Throwable cause) {
		super(message, cause);
	}

}
