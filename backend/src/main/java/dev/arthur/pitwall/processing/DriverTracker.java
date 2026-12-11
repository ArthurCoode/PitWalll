package dev.arthur.pitwall.processing;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Set;

import dev.arthur.pitwall.domain.CompletedLap;
import dev.arthur.pitwall.domain.LapFilter;
import dev.arthur.pitwall.domain.NeutralizationTimeline;
import dev.arthur.pitwall.domain.Pace;
import dev.arthur.pitwall.domain.PitWindow;
import dev.arthur.pitwall.domain.TyreDegradation;

/**
 * Estado de um piloto dentro de uma sala, atualizado evento a evento.
 */
final class DriverTracker {

	private final int number;

	private Integer position;

	private Double gapToLeader;

	private Double interval;

	private Integer lapsDown;

	private final List<CompletedLap> laps = new ArrayList<>();

	private final Set<Integer> pitInLaps = new HashSet<>();

	private int pitStops;

	private Integer stintNumber;

	private String compound;

	private Integer stintLapStart;

	private Integer tyreAgeAtStart;

	private Double lastLap;

	private Double bestLap;

	private OptionalDouble pace = OptionalDouble.empty();

	private OptionalDouble paceDelta = OptionalDouble.empty();

	private OptionalDouble degradation = OptionalDouble.empty();

	private OptionalDouble lapsToCatch = OptionalDouble.empty();

	private OptionalInt pitWindow = OptionalInt.empty();

	private boolean retired;

	DriverTracker(int number) {
		this.number = number;
	}

	void position(Integer value) {
		position = value;
	}

	/** A API manda gap e intervalo nulos de vez em quando; aí mantemos o último valor conhecido. */
	void interval(Double gap, Double ahead, Integer down) {
		if (down != null) {
			lapsDown = down;
			gapToLeader = null;
		}
		else if (gap != null) {
			lapsDown = null;
			gapToLeader = gap;
		}
		if (ahead != null) {
			interval = ahead;
		}
	}

	void lapCompleted(int lapNumber, double seconds, Instant end, boolean pitOutLap) {
		Instant start = end.minusNanos((long) (seconds * 1_000_000_000L));
		laps.add(new CompletedLap(lapNumber, seconds, start, end, pitOutLap));
		lastLap = seconds;
		bestLap = bestLap == null ? seconds : Math.min(bestLap, seconds);
	}

	void stintStarted(int number, String newCompound, Integer lapStart, Integer ageAtStart) {
		stintNumber = number;
		compound = newCompound;
		stintLapStart = lapStart;
		tyreAgeAtStart = ageAtStart;
	}

	/** O pit stop chega depois da volta de entrada: a volta {@code lapNumber} passa a ser excluída do ritmo. */
	void pitStop(Integer lapNumber) {
		pitStops++;
		if (lapNumber != null) {
			pitInLaps.add(lapNumber);
		}
	}

	void recomputeOwnMetrics(NeutralizationTimeline neutralizations, int paceWindow, TyreDegradation model,
			double pitLoss) {
		List<CompletedLap> clean = LapFilter.representative(laps, pitInLaps, neutralizations);
		pace = Pace.recent(clean, paceWindow);
		if (stintLapStart == null || tyreAgeAtStart == null) {
			degradation = OptionalDouble.empty();
			pitWindow = OptionalInt.empty();
			return;
		}
		degradation = model.slope(clean.stream()
			.filter(lap -> lap.lapNumber() >= stintLapStart)
			.map(lap -> new TyreDegradation.StintLap(lap.lapNumber(),
					tyreAgeAtStart + lap.lapNumber() - stintLapStart, lap.seconds()))
			.toList());
		pitWindow = PitWindow.lapsUntilOpen(degradation, tyreAge(), pitLoss);
	}

	void retired(boolean value) {
		retired = value;
	}

	boolean retired() {
		return retired;
	}

	/** Última volta completada (0 se nenhuma). Usa o número, porque a volta 1 às vezes vem sem tempo. */
	int lapsCompleted() {
		return laps.isEmpty() ? 0 : laps.getLast().lapNumber();
	}

	Integer lapsDown() {
		return lapsDown;
	}

	Double intervalAhead() {
		return interval;
	}

	OptionalDouble degradation() {
		return degradation;
	}

	OptionalInt pitWindow() {
		return pitWindow;
	}

	Integer stint() {
		return stintNumber;
	}

	Integer lap() {
		return currentLap();
	}

	void recomputeRelative(DriverTracker ahead) {
		paceDelta = ahead == null ? OptionalDouble.empty() : Pace.delta(pace, ahead.pace);
		lapsToCatch = Pace.lapsToCatch(interval, paceDelta);
	}

	Integer position() {
		return position;
	}

	int number() {
		return number;
	}

	/** Volta em andamento: a seguinte à última completada. */
	private Integer currentLap() {
		return laps.isEmpty() ? null : laps.getLast().lapNumber() + 1;
	}

	Integer tyreAge() {
		Integer lap = currentLap();
		if (tyreAgeAtStart == null || stintLapStart == null || lap == null) {
			return tyreAgeAtStart;
		}
		return tyreAgeAtStart + Math.max(0, lap - stintLapStart);
	}

	/**
	 * Visão publicada do piloto. É comparada campo a campo com a anterior para gerar os deltas.
	 */
	Map<String, Object> view() {
		Map<String, Object> view = new LinkedHashMap<>();
		view.put("driverNumber", number);
		view.put("position", position);
		view.put("gapToLeader", round(gapToLeader));
		view.put("interval", round(interval));
		view.put("lapsDown", lapsDown);
		view.put("lap", currentLap());
		view.put("lastLap", round(lastLap));
		view.put("bestLap", round(bestLap));
		view.put("compound", compound);
		view.put("tyreAge", tyreAge());
		view.put("stint", stintNumber);
		view.put("pitStops", pitStops);
		view.put("pace", round(pace));
		view.put("paceDelta", round(paceDelta));
		view.put("degradation", round(degradation));
		view.put("pitWindow", pitWindow.isPresent() ? pitWindow.getAsInt() : null);
		view.put("retired", retired);
		view.put("lapsToCatch", lapsToCatch.isPresent() ? Math.round(lapsToCatch.getAsDouble() * 10) / 10.0 : null);
		return view;
	}

	private static Double round(Double value) {
		return value == null ? null : Math.round(value * 1000) / 1000.0;
	}

	private static Double round(OptionalDouble value) {
		return value.isPresent() ? round(value.getAsDouble()) : null;
	}

}
