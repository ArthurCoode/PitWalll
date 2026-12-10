package dev.arthur.pitwall.ingestion.openf1;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

import dev.arthur.pitwall.ingestion.openf1.SlidingWindowRateLimiter.Limit;

class SlidingWindowRateLimiterTest {

	/** Relógio falso: "dormir" só avança o tempo, sem esperar de verdade. */
	private final AtomicLong clock = new AtomicLong();

	private final SlidingWindowRateLimiter limiter = new SlidingWindowRateLimiter(
			List.of(new Limit(3, Duration.ofSeconds(1)), new Limit(30, Duration.ofMinutes(1))), clock::get,
			duration -> clock.addAndGet(duration.toNanos()));

	@Test
	void releasesUpToThreeRequestsPerSecond() throws InterruptedException {
		List<Long> times = acquire(4);

		assertThat(times.subList(0, 3)).containsOnly(0L);
		assertThat(times.get(3)).isEqualTo(Duration.ofSeconds(1).toNanos());
	}

	@Test
	void neverExceedsThirtyRequestsInAnySixtySecondWindow() throws InterruptedException {
		List<Long> times = acquire(100);

		long minute = Duration.ofMinutes(1).toNanos();
		for (int i = 0; i < times.size(); i++) {
			long windowStart = times.get(i);
			long inWindow = times.stream().filter(t -> t >= windowStart && t < windowStart + minute).count();
			assertThat(inWindow).as("requisições a partir de t=%d", windowStart).isLessThanOrEqualTo(30);
		}
	}

	@Test
	void the31stRequestWaitsForTheFirstToLeaveTheMinuteWindow() throws InterruptedException {
		List<Long> times = acquire(31);

		assertThat(times.get(30)).isEqualTo(times.get(0) + Duration.ofMinutes(1).toNanos());
	}

	private List<Long> acquire(int count) throws InterruptedException {
		List<Long> times = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			limiter.acquire();
			times.add(clock.get());
		}
		return times;
	}

}
