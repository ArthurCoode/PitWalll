package dev.arthur.pitwall.ingestion;

/**
 * A thread do import foi interrompida (por exemplo, no desligamento da aplicação).
 * O job continua como RUNNING e é retomado na próxima inicialização.
 */
public class ImportInterruptedException extends RuntimeException {

	public ImportInterruptedException(InterruptedException cause) {
		super("Import interrompido", cause);
	}

}
