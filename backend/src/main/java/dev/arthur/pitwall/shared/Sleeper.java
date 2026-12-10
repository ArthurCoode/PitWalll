package dev.arthur.pitwall.shared;

import java.time.Duration;

/**
 * Abstração de "esperar um tempo". Em produção usa {@link Thread#sleep(Duration)};
 * nos testes, uma implementação falsa avança um relógio controlado, sem esperar de verdade.
 */
@FunctionalInterface
public interface Sleeper {

	Sleeper SYSTEM = Thread::sleep;

	void sleep(Duration duration) throws InterruptedException;

}
