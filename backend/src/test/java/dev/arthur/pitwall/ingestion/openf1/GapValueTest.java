package dev.arthur.pitwall.ingestion.openf1;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

class GapValueTest {

	@Test
	void numberBecomesSeconds() {
		assertThat(GapValue.parse(21.976)).isEqualTo(new GapValue(new BigDecimal("21.976"), null));
	}

	@Test
	void lappedTextBecomesLapsDown() {
		assertThat(GapValue.parse("+1 LAP")).isEqualTo(new GapValue(null, 1));
		assertThat(GapValue.parse("+2 LAPS")).isEqualTo(new GapValue(null, 2));
	}

	@Test
	void numericTextIsAccepted() {
		assertThat(GapValue.parse("+3.250")).isEqualTo(new GapValue(new BigDecimal("3.250"), null));
	}

	@Test
	void nullOrUnknownBecomesEmpty() {
		assertThat(GapValue.parse(null)).isEqualTo(GapValue.EMPTY);
		assertThat(GapValue.parse("LEADER?")).isEqualTo(GapValue.EMPTY);
	}

}
