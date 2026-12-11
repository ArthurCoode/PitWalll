package dev.arthur.pitwall.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.OptionalDouble;

import org.junit.jupiter.api.Test;

class UndercutRuleTest {

	private static UndercutRule.Car car(int n, Double interval, int tyreAge, double degradation, boolean windowOpen) {
		return new UndercutRule.Car(n, interval, null, tyreAge, OptionalDouble.of(degradation), windowOpen, 16, false);
	}

	@Test
	void closeCarOnOlderDegradingTyresThreatensTheCarAhead() {
		List<UndercutRule.Threat> threats = UndercutRule.threats(
				List.of(car(23, 5.0, 8, 0.13, false), car(55, 1.0, 15, 0.21, true)), 71);

		assertThat(threats).singleElement().satisfies(t -> {
			assertThat(t.attacker()).isEqualTo(55);
			assertThat(t.target()).isEqualTo(23);
		});
	}

	@Test
	void eachConditionIsRequired() {
		UndercutRule.Car ahead = car(23, 5.0, 8, 0.13, false);
		assertThat(UndercutRule.threats(List.of(ahead, car(55, 3.5, 15, 0.21, true)), 71)).as("longe").isEmpty();
		assertThat(UndercutRule.threats(List.of(ahead, car(55, 1.0, 9, 0.21, true)), 71)).as("pneu novo").isEmpty();
		assertThat(UndercutRule.threats(List.of(ahead, car(55, 1.0, 15, 0.21, false)), 71)).as("janela fechada").isEmpty();
		assertThat(UndercutRule.threats(List.of(ahead, car(55, 1.0, 15, 0.15, true)), 71)).as("diferença pequena").isEmpty();
		assertThat(UndercutRule.threats(List.of(ahead, car(55, 1.0, 15, 0.21, true)), 24)).as("fim da corrida").isEmpty();
	}

	@Test
	void negativeDegradationIsNotWear() {
		assertThat(UndercutRule.threats(List.of(car(87, 1.0, 12, -0.74, false), car(10, 0.7, 14, -0.70, true)), 71))
			.isEmpty();
	}

	@Test
	void carsOnDifferentLapsAreNotFighting() {
		UndercutRule.Car lapped = new UndercutRule.Car(18, 1.0, 1, 15, OptionalDouble.of(0.3), true, 16, false);

		assertThat(UndercutRule.threats(List.of(car(23, 5.0, 8, 0.05, false), lapped), 71)).isEmpty();
	}

}
