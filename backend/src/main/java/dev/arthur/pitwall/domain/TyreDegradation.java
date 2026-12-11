package dev.arthur.pitwall.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.OptionalDouble;

/**
 * Degradação do pneu: quantos segundos por volta o piloto perde conforme o pneu envelhece.
 *
 * <p>É a inclinação da reta de "tempo de volta" × "idade do pneu", dentro do stint, estimada pelo
 * método de <b>Theil–Sen</b>: a mediana das inclinações entre todos os pares de voltas. Com mínimos
 * quadrados, uma única volta atípica (tráfego, carro danificado, erro) arrasta a reta inteira; com a
 * mediana, ela precisa ser quase um terço das voltas para mudar o resultado.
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
		List<Double> slopes = new ArrayList<>();
		for (int i = 0; i < laps.size(); i++) {
			for (int j = i + 1; j < laps.size(); j++) {
				StintLap a = laps.get(i);
				StintLap b = laps.get(j);
				if (a.tyreAge() != b.tyreAge()) {
					slopes.add((corrected(b) - corrected(a)) / (b.tyreAge() - a.tyreAge()));
				}
			}
		}
		if (slopes.isEmpty()) {
			return OptionalDouble.empty();
		}
		Collections.sort(slopes);
		int n = slopes.size();
		return OptionalDouble.of(n % 2 == 1 ? slopes.get(n / 2) : (slopes.get(n / 2 - 1) + slopes.get(n / 2)) / 2);
	}

	private double corrected(StintLap lap) {
		return lap.seconds() + fuelEffectPerLap * lap.lapNumber();
	}

}
