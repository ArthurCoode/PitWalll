package dev.arthur.pitwall.processing;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class RaceStateTest {

	private static final Instant T0 = Instant.parse("2025-11-09T17:00:00Z");

	private final RaceState state = new RaceState(5, 0.04);

	private long nextId = 1;

	private IncomingEvent event(String type, Integer driver, Instant ts, Map<String, Object> payload) {
		return new IncomingEvent(new StreamId(1000, nextId++), 0, type, driver, ts, payload);
	}

	@Test
	void publishesOnlyTheFieldsThatChanged() {
		state.apply(event("POSITION", 4, T0, Map.of("position", 1)));
		state.apply(event("INTERVAL", 4, T0, Map.of("gapToLeader", 0.0, "interval", 0.0)));
		state.drain();

		state.apply(event("INTERVAL", 4, T0.plusSeconds(4), Map.of("gapToLeader", 0.0, "interval", 0.0)));
		assertThat(state.drain().messages()).isEmpty();

		state.apply(event("POSITION", 4, T0.plusSeconds(8), Map.of("position", 2)));
		List<Map<String, Object>> messages = state.drain().messages();
		assertThat(messages).hasSize(1);
		assertThat(messages.getFirst()).containsEntry("kind", "DRIVER_UPDATE")
			.containsEntry("changes", Map.of("position", 2));
	}

	@Test
	void ignoresEventsAlreadyApplied() {
		IncomingEvent pit = event("PIT_STOP", 1, T0, Map.of("lapNumber", 7));

		assertThat(state.apply(pit)).isTrue();
		assertThat(state.apply(pit)).isFalse();
		state.drain();

		assertThat(state.meta()).containsEntry("lastEventId", "1000-1");
	}

	@Test
	void ignoresEventsFromAnOlderEpoch() {
		state.restore(10, null, 2);

		assertThat(state.apply(new IncomingEvent(new StreamId(1, 1), 1, "PIT_STOP", 1, T0, Map.of("lapNumber", 7))))
			.isFalse();
	}

	@Test
	void seqKeepsIncreasingAcrossBatches() {
		state.apply(event("POSITION", 1, T0, Map.of("position", 1)));
		long first = (long) state.drain().messages().getLast().get("seq");
		state.apply(event("POSITION", 1, T0, Map.of("position", 2)));
		long second = (long) state.drain().messages().getLast().get("seq");

		assertThat(second).isGreaterThan(first);
	}

	@Test
	void safetyCarChangesTrackStatusAndRemovesLapsFromPace() {
		for (int lap = 2; lap <= 6; lap++) {
			completeLap(1, lap, 72.0);
		}
		state.drain();
		assertThat(driverView(1)).containsEntry("pace", 72.0);

		state.apply(event("RACE_CONTROL", null, T0.plusSeconds(75L * 6 + 5),
				Map.of("category", "SafetyCar", "message", "SAFETY CAR DEPLOYED")));
		completeLap(1, 7, 110.0);
		List<Map<String, Object>> messages = state.drain().messages();

		assertThat(messages).anyMatch(m -> "TRACK_STATUS".equals(m.get("kind")) && "SAFETY_CAR".equals(m.get("status")));
		assertThat(driverView(1)).containsEntry("pace", 72.0).containsEntry("lastLap", 110.0);
	}

	@Test
	void pitStopExcludesTheInLapRetroactively() {
		for (int lap = 2; lap <= 5; lap++) {
			completeLap(1, lap, 72.0);
		}
		completeLap(1, 6, 90.0); // volta de entrada nos boxes
		state.drain();
		assertThat((Double) driverView(1).get("pace")).isGreaterThan(72.0);

		state.apply(event("PIT_STOP", 1, T0.plusSeconds(75L * 6 + 20), Map.of("lapNumber", 6)));
		state.drain();

		assertThat(driverView(1)).containsEntry("pace", 72.0).containsEntry("pitStops", 1);
	}

	@Test
	void lappedDriverShowsLapsDown() {
		state.apply(event("INTERVAL", 44, T0, Map.of("lapsDown", 1, "interval", 21.9)));

		assertThat(state.drain().changedDrivers().get(44)).containsEntry("lapsDown", 1)
			.containsEntry("gapToLeader", null)
			.containsEntry("interval", 21.9);
	}

	@Test
	void positionsAccumulateUntilTheNextPositionsMessage() {
		state.apply(event("LOCATION", 1, T0, Map.of("x", 10, "y", 20)));
		assertThat(state.drain(false).messages()).isEmpty();
		state.apply(event("LOCATION", 1, T0.plusMillis(270), Map.of("x", 15, "y", 25)));

		List<Map<String, Object>> messages = state.drain(true).messages();

		assertThat(messages).hasSize(1);
		assertThat(messages.getFirst()).containsEntry("kind", "POSITIONS");
		assertThat((List<?>) messages.getFirst().get("samples")).hasSize(2);
		assertThat(state.hasPendingPositions()).isFalse();
	}

	@Test
	void carThatStopsCompletingLapsIsMarkedRetiredOnce() {
		for (int lap = 2; lap <= 5; lap++) {
			completeLap(1, lap, 72.0);
			if (lap <= 2) {
				completeLap(44, lap, 72.5);
			}
		}
		List<Map<String, Object>> messages = state.drain().messages();

		assertThat(messages).filteredOn(m -> "INSIGHT".equals(m.get("kind")))
			.singleElement()
			.satisfies(m -> assertThat(m).containsEntry("type", "RETIREMENT").containsEntry("driverNumber", 44));
		assertThat(state.view(44)).containsEntry("retired", true);
		assertThat(state.view(1)).containsEntry("retired", false);

		completeLap(1, 6, 72.0);
		assertThat(state.drain().messages()).noneMatch(m -> "INSIGHT".equals(m.get("kind")));
	}

	@Test
	void raceControlAndInsightsGoToTheFeedInTheSnapshotMeta() {
		state.apply(event("RACE_CONTROL", null, T0, Map.of("category", "Flag", "flag", "YELLOW", "message", "YELLOW IN TRACK SECTOR 4")));
		state.drain();

		@SuppressWarnings("unchecked")
		List<Map<String, Object>> feed = (List<Map<String, Object>>) state.meta().get("feed");
		assertThat(feed).singleElement().satisfies(m -> {
			assertThat(m).containsEntry("kind", "RACE_CONTROL").containsEntry("message", "YELLOW IN TRACK SECTOR 4");
			assertThat(m.get("seq")).isNotNull();
		});
	}

	private void completeLap(int driver, int lap, double seconds) {
		Instant end = T0.plusSeconds(75L * lap);
		state.apply(event("LAP_COMPLETED", driver, end,
				Map.of("lapNumber", lap, "lapDuration", seconds, "isPitOutLap", false)));
	}

	private Map<String, Object> driverView(int driver) {
		state.drain();
		return state.view(driver);
	}

}
