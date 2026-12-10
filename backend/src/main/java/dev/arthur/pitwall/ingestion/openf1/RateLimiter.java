package dev.arthur.pitwall.ingestion.openf1;

/**
 * Controla o ritmo das chamadas a uma API externa.
 */
public interface RateLimiter {

	/**
	 * Bloqueia a thread atual até que uma nova requisição possa ser feita sem violar o limite.
	 */
	void acquire() throws InterruptedException;

}
