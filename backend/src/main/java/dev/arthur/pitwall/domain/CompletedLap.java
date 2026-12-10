package dev.arthur.pitwall.domain;

import java.time.Instant;

/**
 * Volta completada por um piloto.
 *
 * @param pitOutLap volta de saída dos boxes (marcada pela própria fonte de dados)
 */
public record CompletedLap(int lapNumber, double seconds, Instant start, Instant end, boolean pitOutLap) {

	public CompletedLap {
		if (seconds <= 0) {
			throw new IllegalArgumentException("duração da volta deve ser positiva");
		}
	}

}
