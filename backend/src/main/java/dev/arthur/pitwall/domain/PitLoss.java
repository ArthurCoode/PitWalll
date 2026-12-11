package dev.arthur.pitwall.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Quanto tempo uma parada custa nesta pista, estimado das paradas da própria corrida.
 *
 * <p>Para cada parada: volta de entrada + volta de saída − 2 × uma volta normal do piloto naquele
 * trecho (mediana das voltas limpas por perto). O resultado é a mediana entre as paradas, o que
 * absorve as feitas sob safety car (custam menos) e as lentas.
 *
 * <p>Ficam de fora: paradas paradas por mais de {@link #MAX_STATIONARY} s (reparo, punição cumprida
 * no box), paradas sem voltas de referência suficientes e resultados implausíveis.
 */
public final class PitLoss {

	/** Tempo parado acima do qual não é uma troca de pneus normal. */
	public static final double MAX_STATIONARY = 6.0;

	public static final int MIN_REFERENCE_LAPS = 3;

	static final double MIN_PLAUSIBLE = 10.0;

	static final double MAX_PLAUSIBLE = 45.0;

	/**
	 * Uma parada: tempos das voltas de entrada e de saída, tempo parado (pode faltar) e as voltas
	 * limpas do mesmo piloto por perto.
	 */
	public record Stop(double inLap, double outLap, Double stationary, List<Double> referenceLaps) {
	}

	/** Perda estimada em segundos e quantas paradas entraram na conta. */
	public record Estimate(double seconds, int stops) {
	}

	private PitLoss() {
	}

	public static Optional<Estimate> estimate(List<Stop> stops) {
		List<Double> losses = new ArrayList<>();
		for (Stop stop : stops) {
			if (stop.stationary() != null && stop.stationary() > MAX_STATIONARY) {
				continue;
			}
			if (stop.referenceLaps().size() < MIN_REFERENCE_LAPS) {
				continue;
			}
			double loss = stop.inLap() + stop.outLap() - 2 * median(stop.referenceLaps());
			if (loss >= MIN_PLAUSIBLE && loss <= MAX_PLAUSIBLE) {
				losses.add(loss);
			}
		}
		if (losses.isEmpty()) {
			return Optional.empty();
		}
		return Optional.of(new Estimate(median(losses), losses.size()));
	}

	static double median(List<Double> values) {
		List<Double> sorted = values.stream().sorted().toList();
		int n = sorted.size();
		return n % 2 == 1 ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2;
	}

}
