package dev.arthur.pitwall.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.OptionalDouble;

import org.junit.jupiter.api.Test;

class PitWindowTest {

	@Test
	void opensWhenAccumulatedWearExceedsThePitLoss() {
		// 0,1 s/volta: perda acumulada 0,1 × a(a+1)/2 passa de 22 s com a = 21 (23,1 s).
		assertThat(PitWindow.lapsUntilOpen(OptionalDouble.of(0.1), 15, 22.0)).hasValue(6);
		assertThat(PitWindow.lapsUntilOpen(OptionalDouble.of(0.1), 21, 22.0)).hasValue(0);
		assertThat(PitWindow.lapsUntilOpen(OptionalDouble.of(0.1), 30, 22.0)).hasValue(0);
	}

	@Test
	void noWindowWithoutMeasurableWear() {
		assertThat(PitWindow.lapsUntilOpen(OptionalDouble.empty(), 15, 22.0)).isEmpty();
		assertThat(PitWindow.lapsUntilOpen(OptionalDouble.of(-0.2), 15, 22.0)).isEmpty();
		assertThat(PitWindow.lapsUntilOpen(OptionalDouble.of(0.1), null, 22.0)).isEmpty();
	}

	@Test
	void pitLossIsTheMedianOfNormalStops() {
		assertThat(PitWindow.pitLoss(List.of(23.2, 40.1, 22.9, 34.6, 23.5))).isEqualTo(23.2);
		assertThat(PitWindow.pitLoss(List.of())).isEqualTo(PitWindow.DEFAULT_PIT_LOSS);
	}

}
