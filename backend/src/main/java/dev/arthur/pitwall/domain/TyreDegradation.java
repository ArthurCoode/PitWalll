package dev.arthur.pitwall.domain;

import java.util.List;
import java.util.OptionalDouble;

/**
 * Degradação do pneu: quantos segundos por volta o piloto perde conforme o pneu envelhece.
 *
 * <p>É a inclinação da reta de mínimos quadrados de "tempo de volta" × "idade do pneu", dentro do stint.
 *
 * <p><b>Correção de combustível:</b> o carro fica mais leve a cada volta e ganha tempo por isso. Sem
 * corrigir, esse ganho esconde parte do desgaste e a degradação sai subestimada. O tempo observado é
 * aproximadamente {@code base + degradação × idade - combustível × volta}; somando
 * {@code combustível × volta} de volta, sobra só o efeito do pneu.
 */
public final class TyreDegradation {

	/** Ganho típico por volta pela queima de combustível, em segundos. */
	public static final double DEFAULT_FUEL_EFFECT = 0.04;

	public static final int MIN_LAPS = 4;

	public record StintLap(int lapNumber, int tyreAge, double seconds) {
	}

	private final double fuelEffectPerLap;

	public TyreDegradation(double fuelEffectPerLap) {
		this.fuelEffectPerLap = fuelEffectPerLap;
	}

	public OptionalDouble slope(List<StintLap> laps) {
		if (laps.size() < MIN_LAPS) {
			return OptionalDouble.empty();
		}
		int n = laps.size();
		double sumX = 0;
		double sumY = 0;
		for (StintLap lap : laps) {
			sumX += lap.tyreAge();
			sumY += corrected(lap);
		}
		double meanX = sumX / n;
		double meanY = sumY / n;
		double covariance = 0;
		double varianceX = 0;
		for (StintLap lap : laps) {
			double dx = lap.tyreAge() - meanX;
			covariance += dx * (corrected(lap) - meanY);
			varianceX += dx * dx;
		}
		if (varianceX == 0) {
			return OptionalDouble.empty();
		}
		return OptionalDouble.of(covariance / varianceX);
	}

	private double corrected(StintLap lap) {
		return lap.seconds() + fuelEffectPerLap * lap.lapNumber();
	}

}
