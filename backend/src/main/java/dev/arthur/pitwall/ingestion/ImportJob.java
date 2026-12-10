package dev.arthur.pitwall.ingestion;

import java.time.Instant;
import java.util.UUID;

/**
 * @param step etapa em andamento (ou onde parou)
 * @param cursor numa etapa com janela, o início da próxima janela a importar
 */
public record ImportJob(
		UUID id,
		int sessionKey,
		ImportStatus status,
		ImportStep step,
		Instant cursor,
		String error,
		Instant createdAt,
		Instant updatedAt) {
}
