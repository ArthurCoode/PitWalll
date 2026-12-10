package dev.arthur.pitwall.domain;

import java.util.List;
import java.util.OptionalDouble;

/**
 * Ritmo recente: média das últimas N voltas representativas.
 *
 * <p>Exige um mínimo de voltas para não chamar de "ritmo" uma volta isolada.
 */
public final class Pace {

	public static final int DEFAULT_WINDOW = 5;

	public static final int MIN_LAPS = 3;

	private Pace() {
	}

	public static OptionalDouble recent(List<CompletedLap> representativeLaps, int window) {
		if (representativeLaps.size() < MIN_LAPS) {
			return OptionalDouble.empty();
		}
		return representativeLaps.subList(Math.max(0, representativeLaps.size() - window), representativeLaps.size())
			.stream()
			.mapToDouble(CompletedLap::seconds)
			.average();
	}

	/**
	 * Diferença de ritmo para o carro da frente. Positivo: mais lento que ele. Negativo: está alcançando.
	 */
	public static OptionalDouble delta(OptionalDouble mine, OptionalDouble ahead) {
		if (mine.isEmpty() || ahead.isEmpty()) {
			return OptionalDouble.empty();
		}
		return OptionalDouble.of(mine.getAsDouble() - ahead.getAsDouble());
	}

	/**
	 * Em quantas voltas o carro de trás alcança o da frente, mantidos os ritmos atuais.
	 * Só existe quando ele é mais rápido ({@code paceDelta < 0}) e o intervalo é conhecido.
	 */
	public static OptionalDouble lapsToCatch(Double intervalSeconds, OptionalDouble paceDelta) {
		if (intervalSeconds == null || intervalSeconds <= 0 || paceDelta.isEmpty() || paceDelta.getAsDouble() >= 0) {
			return OptionalDouble.empty();
		}
		return OptionalDouble.of(intervalSeconds / -paceDelta.getAsDouble());
	}

}
