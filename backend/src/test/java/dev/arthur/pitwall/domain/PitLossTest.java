package dev.arthur.pitwall.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;

import org.junit.jupiter.api.Test;

class PitLossTest {

	private static final List<Double> PACE_75 = List.of(75.2, 74.8, 75.0, 75.1, 74.9);

	@Test
	void inLapPlusOutLapMinusTwoNormalLaps() {
		// Interlagos, bandeira verde: entrada 80, saída 92, ritmo 75 → 22 s.
		var estimate = PitLoss.estimate(List.of(new PitLoss.Stop(80.0, 92.0, 2.4, PACE_75)));

		assertThat(estimate).hasValueSatisfying(e -> {
			assertThat(e.seconds()).isCloseTo(22.0, within(1e-9));
			assertThat(e.stops()).isEqualTo(1);
		});
	}

	@Test
	void medianAbsorbsStopsUnderSafetyCar() {
		var estimate = PitLoss.estimate(List.of(new PitLoss.Stop(80.0, 92.0, 2.4, PACE_75),
				new PitLoss.Stop(80.5, 92.5, 2.2, PACE_75), new PitLoss.Stop(80.2, 91.8, 2.6, PACE_75),
				// sob safety car: voltas lentas, mas o ritmo de referência também; custa só ~12 s
				new PitLoss.Stop(110.0, 112.0, 2.5, List.of(105.0, 105.0, 105.0))));

		assertThat(estimate.orElseThrow().seconds()).isCloseTo(22.0, within(0.3));
		assertThat(estimate.orElseThrow().stops()).isEqualTo(4);
	}

	@Test
	void ignoresRepairsImplausibleResultsAndStopsWithoutReference() {
		var estimate = PitLoss.estimate(List.of(new PitLoss.Stop(80.0, 110.0, 18.5, PACE_75), // reparo
				new PitLoss.Stop(80.0, 92.0, null, List.of(75.0, 75.0)), // poucas voltas de referência
				new PitLoss.Stop(76.0, 77.0, 2.0, PACE_75))); // 3 s: não é uma parada de verdade

		assertThat(estimate).isEmpty();
	}

}
