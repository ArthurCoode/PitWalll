package dev.arthur.pitwall.replay;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonRawValue;

/**
 * Evento bruto publicado no stream {@code pitwall:events:{roomId}} (contrato v1, docs/plano.md seção 5).
 *
 * @param epoch muda a cada SEEK; consumidores descartam eventos de época anterior
 * @param payload JSON já montado pelo banco; é embutido como está, sem nova serialização
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ReplayEvent(
		int v,
		long epoch,
		String type,
		int sessionKey,
		Integer driverNumber,
		Instant ts,
		@JsonRawValue String payload) {

	public static final int VERSION = 1;

}
