package dev.arthur.pitwall.ingestion.openf1;

import java.time.Duration;

/**
 * Retry com backoff exponencial: a espera dobra a cada nova tentativa, até um teto.
 * Ex.: 2 s, 4 s, 8 s, 16 s... limitado a {@code maxBackoff}.
 */
public record RetryPolicy(int maxRetries, Duration initialBackoff, Duration maxBackoff) {

	public RetryPolicy {
		if (maxRetries < 0) {
			throw new IllegalArgumentException("maxRetries não pode ser negativo");
		}
		if (initialBackoff.isNegative() || maxBackoff.compareTo(initialBackoff) < 0) {
			throw new IllegalArgumentException("backoff inválido");
		}
	}

	/**
	 * @param retry número da nova tentativa, começando em 1
	 */
	public Duration backoffFor(int retry) {
		if (retry < 1) {
			throw new IllegalArgumentException("retry começa em 1");
		}
		int exponent = Math.min(retry - 1, 30);
		Duration backoff = initialBackoff.multipliedBy(1L << exponent);
		return backoff.compareTo(maxBackoff) > 0 ? maxBackoff : backoff;
	}

}
