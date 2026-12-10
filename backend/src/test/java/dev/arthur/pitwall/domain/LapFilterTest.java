package dev.arthur.pitwall.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

class LapFilterTest {

	private static final Instant T0 = Instant.parse("2025-11-09T17:00:00Z");

	private static CompletedLap lap(int number, boolean pitOut) {
		Instant start = T0.plusSeconds(75L * (number - 1));
		return new CompletedLap(number, 75, start, start.plusSeconds(75), pitOut);
	}

	@Test
	void excludesFirstLapPitLapsAndNeutralizedLaps() {
		NeutralizationTimeline sc = new NeutralizationTimeline();
		sc.start(T0.plusSeconds(75L * 4 + 10)); // durante a volta 5
		sc.end(T0.plusSeconds(75L * 5 + 20)); // termina durante a volta 6

		List<CompletedLap> laps = List.of(lap(1, false), lap(2, false), lap(3, false), lap(4, true), lap(5, false),
				lap(6, false), lap(7, false), lap(8, false));

		assertThat(LapFilter.representative(laps, Set.of(3), sc)).extracting(CompletedLap::lapNumber)
			.containsExactly(2, 7, 8);
	}

	@Test
	void openNeutralizationExcludesLapsThatReachIt() {
		NeutralizationTimeline vsc = new NeutralizationTimeline();
		vsc.start(T0.plusSeconds(100));

		assertThat(vsc.active()).isTrue();
		assertThat(vsc.overlaps(T0, T0.plusSeconds(90))).isFalse();
		assertThat(vsc.overlaps(T0.plusSeconds(90), T0.plusSeconds(170))).isTrue();
	}

}
