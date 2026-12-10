package dev.arthur.pitwall.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

class TimeWindowTest {

	private static final Instant T0 = Instant.parse("2025-11-09T16:00:00Z");

	@Test
	void splitsIntoContiguousWindowsWithShorterLastOne() {
		List<TimeWindow> windows = TimeWindow.split(T0, T0.plus(Duration.ofMinutes(40)), Duration.ofMinutes(15));

		assertThat(windows).containsExactly(
				new TimeWindow(T0, T0.plus(Duration.ofMinutes(15))),
				new TimeWindow(T0.plus(Duration.ofMinutes(15)), T0.plus(Duration.ofMinutes(30))),
				new TimeWindow(T0.plus(Duration.ofMinutes(30)), T0.plus(Duration.ofMinutes(40))));
	}

	@Test
	void emptyWhenRangeIsEmpty() {
		assertThat(TimeWindow.split(T0, T0, Duration.ofMinutes(15))).isEmpty();
	}

}
