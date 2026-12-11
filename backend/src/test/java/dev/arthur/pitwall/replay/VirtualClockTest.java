package dev.arthur.pitwall.replay;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;

import dev.arthur.pitwall.MutableClock;

class VirtualClockTest {

	private static final Instant SESSION = Instant.parse("2025-11-09T16:55:00Z");

	private final MutableClock real = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));

	private final VirtualClock clock = new VirtualClock(real, SESSION, 1);

	@Test
	void startsPausedAtTheSessionStart() {
		real.advance(Duration.ofMinutes(5));

		assertThat(clock.playing()).isFalse();
		assertThat(clock.now()).isEqualTo(SESSION);
	}

	@Test
	void advancesWithRealTimeTimesSpeed() {
		clock.setSpeed(10);
		clock.play();
		real.advance(Duration.ofSeconds(3));

		assertThat(clock.now()).isEqualTo(SESSION.plusSeconds(30));
	}

	@Test
	void pauseFreezesAndPlayResumesFromTheSamePoint() {
		clock.play();
		real.advance(Duration.ofSeconds(5));
		clock.pause();
		real.advance(Duration.ofMinutes(10));

		assertThat(clock.now()).isEqualTo(SESSION.plusSeconds(5));

		clock.play();
		real.advance(Duration.ofSeconds(1));
		assertThat(clock.now()).isEqualTo(SESSION.plusSeconds(6));
	}

	@Test
	void changingSpeedMidwayDoesNotJump() {
		clock.play();
		real.advance(Duration.ofSeconds(10));
		clock.setSpeed(5);

		assertThat(clock.now()).isEqualTo(SESSION.plusSeconds(10));

		real.advance(Duration.ofSeconds(2));
		assertThat(clock.now()).isEqualTo(SESSION.plusSeconds(20));
	}

	@Test
	void seekMovesTheClockAndKeepsPlayingAtTheSameSpeed() {
		clock.setSpeed(5);
		clock.play();
		real.advance(Duration.ofSeconds(2));
		clock.seek(SESSION.plusSeconds(3_000));
		real.advance(Duration.ofSeconds(2));

		assertThat(clock.playing()).isTrue();
		assertThat(clock.now()).isEqualTo(SESSION.plusSeconds(3_010));
	}

	@Test
	void rejectsSpeedsOutsideTheAllowedSet() {
		assertThatThrownBy(() -> clock.setSpeed(3)).isInstanceOf(InvalidSpeedException.class);
		assertThatThrownBy(() -> new VirtualClock(real, SESSION, 0)).isInstanceOf(InvalidSpeedException.class);
	}

}
