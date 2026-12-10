package dev.arthur.pitwall.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.Instant;
import java.util.List;
import java.util.OptionalDouble;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

class PaceTest {

	@Test
	void averagesTheLastNLaps() {
		List<CompletedLap> laps = laps(80, 79, 75, 74, 73, 72, 71);

		assertThat(Pace.recent(laps, 5).getAsDouble()).isCloseTo(73.0, within(1e-9));
	}

	@Test
	void needsAtLeastThreeLaps() {
		assertThat(Pace.recent(laps(75, 74), 5)).isEmpty();
	}

	@Test
	void positiveDeltaMeansSlowerThanTheCarAhead() {
		assertThat(Pace.delta(OptionalDouble.of(73.5), OptionalDouble.of(73.0)).getAsDouble()).isCloseTo(0.5, within(1e-9));
	}

	@Test
	void lapsToCatchOnlyWhenFaster() {
		assertThat(Pace.lapsToCatch(2.0, OptionalDouble.of(-0.5)).getAsDouble()).isCloseTo(4.0, within(1e-9));
		assertThat(Pace.lapsToCatch(2.0, OptionalDouble.of(0.3))).isEmpty();
		assertThat(Pace.lapsToCatch(null, OptionalDouble.of(-0.3))).isEmpty();
	}

	static List<CompletedLap> laps(double... seconds) {
		Instant t = Instant.parse("2025-11-09T17:00:00Z");
		return IntStream.range(0, seconds.length)
			.mapToObj(i -> new CompletedLap(i + 2, seconds[i], t.plusSeconds(100L * i), t.plusSeconds(100L * i + 90), false))
			.toList();
	}

}
