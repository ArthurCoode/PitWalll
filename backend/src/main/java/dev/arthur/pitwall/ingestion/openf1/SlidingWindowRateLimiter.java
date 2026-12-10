package dev.arthur.pitwall.ingestion.openf1;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.LongSupplier;

import dev.arthur.pitwall.shared.Sleeper;

/**
 * Limitador por janela deslizante ("sliding window log"): guarda o instante das últimas N requisições
 * de cada limite e só libera uma nova quando ela não faria nenhuma janela passar do máximo.
 *
 * <p>Por que não token bucket: um balde de 30 fichas que começa cheio e repõe 0,5 ficha/s permite
 * cerca de 55 requisições no primeiro minuto (as 30 da rajada mais a reposição). A OpenF1 limita
 * "30 por minuto", e a janela deslizante garante isso em qualquer intervalo de 60 s.
 *
 * <p>Thread-safe: vários imports podem compartilhar a mesma instância, e o limite vale para a soma deles.
 */
public final class SlidingWindowRateLimiter implements RateLimiter {

	public record Limit(int permits, Duration period) {

		public Limit {
			if (permits <= 0) {
				throw new IllegalArgumentException("permits deve ser positivo");
			}
			Objects.requireNonNull(period, "period");
			if (period.isZero() || period.isNegative()) {
				throw new IllegalArgumentException("period deve ser positivo");
			}
		}

	}

	private final List<Window> windows;

	private final LongSupplier nanoTime;

	private final Sleeper sleeper;

	private final ReentrantLock lock = new ReentrantLock();

	public SlidingWindowRateLimiter(List<Limit> limits, LongSupplier nanoTime, Sleeper sleeper) {
		if (limits.isEmpty()) {
			throw new IllegalArgumentException("informe ao menos um limite");
		}
		this.windows = limits.stream().map(Window::new).toList();
		this.nanoTime = nanoTime;
		this.sleeper = sleeper;
	}

	public static SlidingWindowRateLimiter system(List<Limit> limits) {
		return new SlidingWindowRateLimiter(limits, System::nanoTime, Sleeper.SYSTEM);
	}

	@Override
	public void acquire() throws InterruptedException {
		while (true) {
			long waitNanos = 0;
			lock.lock();
			try {
				long now = nanoTime.getAsLong();
				for (Window window : windows) {
					waitNanos = Math.max(waitNanos, window.nanosUntilFree(now));
				}
				if (waitNanos == 0) {
					for (Window window : windows) {
						window.record(now);
					}
					return;
				}
			}
			finally {
				lock.unlock();
			}
			// Dorme fora do lock: outras threads podem calcular a própria espera enquanto isso.
			sleeper.sleep(Duration.ofNanos(waitNanos));
		}
	}

	private static final class Window {

		private final int permits;

		private final long periodNanos;

		private final ArrayDeque<Long> timestamps = new ArrayDeque<>();

		Window(Limit limit) {
			this.permits = limit.permits();
			this.periodNanos = limit.period().toNanos();
		}

		long nanosUntilFree(long now) {
			while (!timestamps.isEmpty() && now - timestamps.peekFirst() >= periodNanos) {
				timestamps.pollFirst();
			}
			if (timestamps.size() < permits) {
				return 0;
			}
			return periodNanos - (now - timestamps.peekFirst());
		}

		void record(long now) {
			timestamps.addLast(now);
		}

	}

}
