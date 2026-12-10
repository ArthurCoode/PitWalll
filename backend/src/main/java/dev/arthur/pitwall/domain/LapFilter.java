package dev.arthur.pitwall.domain;

import java.util.List;
import java.util.Set;

/**
 * Seleciona as voltas que representam o ritmo de corrida.
 *
 * <p>Ficam de fora: a volta 1 (largada parada), voltas de saída e de entrada dos boxes e voltas
 * com corrida neutralizada. Sobram as voltas "limpas", em que o tempo reflete carro, pneu e piloto.
 */
public final class LapFilter {

	private LapFilter() {
	}

	/**
	 * @param pitInLaps números das voltas que terminaram com o carro entrando nos boxes
	 */
	public static List<CompletedLap> representative(List<CompletedLap> laps, Set<Integer> pitInLaps,
			NeutralizationTimeline neutralizations) {
		return laps.stream()
			.filter(lap -> lap.lapNumber() > 1)
			.filter(lap -> !lap.pitOutLap())
			.filter(lap -> !pitInLaps.contains(lap.lapNumber()))
			.filter(lap -> !neutralizations.overlaps(lap.start(), lap.end()))
			.toList();
	}

}
