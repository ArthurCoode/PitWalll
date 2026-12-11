package dev.arthur.pitwall.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RetirementTest {

	@Test
	void stoppedCarIsRetiredOnceTheLeaderIsThreeLapsAhead() {
		assertThat(Retirement.retired(39, 37, null)).isFalse();
		assertThat(Retirement.retired(40, 37, null)).isTrue();
	}

	@Test
	void lappedCarStillRunningIsNotRetired() {
		assertThat(Retirement.retired(40, 38, 2)).isFalse();
		assertThat(Retirement.retired(40, 37, 1)).isFalse();
	}

	@Test
	void retirementOnTheFirstLapIsDetectedAfterLapThree() {
		assertThat(Retirement.retired(2, 0, null)).isFalse();
		assertThat(Retirement.retired(3, 0, null)).isTrue();
	}

}
