package dev.arthur.pitwall.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class TyreDegradationTest {

	/** Stint sintético: pneu perde 0,08 s/volta e o combustível devolve 0,04 s/volta. */
	private static List<TyreDegradation.StintLap> stint() {
		List<TyreDegradation.StintLap> laps = new ArrayList<>();
		for (int age = 1; age <= 10; age++) {
			int lapNumber = 20 + age;
			laps.add(new TyreDegradation.StintLap(lapNumber, age, 72.0 + 0.08 * age - 0.04 * lapNumber));
		}
		return laps;
	}

	@Test
	void recoversTheTrueDegradationWithFuelCorrection() {
		assertThat(new TyreDegradation(0.04).slope(stint()).getAsDouble()).isCloseTo(0.08, within(1e-9));
	}

	@Test
	void withoutFuelCorrectionTheDegradationIsUnderestimated() {
		assertThat(new TyreDegradation(0.0).slope(stint()).getAsDouble()).isCloseTo(0.04, within(1e-9));
	}

	@Test
	void oneSlowLapDoesNotDragTheSlope() {
		List<TyreDegradation.StintLap> laps = new ArrayList<>(stint());
		TyreDegradation.StintLap last = laps.removeLast();
		// Tráfego na última volta: 3 s mais lenta. Com mínimos quadrados a inclinação mais que dobraria.
		laps.add(new TyreDegradation.StintLap(last.lapNumber(), last.tyreAge(), last.seconds() + 3.0));

		assertThat(new TyreDegradation(0.04).slope(laps).getAsDouble()).isCloseTo(0.08, within(1e-9));
	}

	@Test
	void needsAMinimumNumberOfLaps() {
		assertThat(new TyreDegradation(0.04).slope(stint().subList(0, 3))).isEmpty();
	}

}
