package dev.arthur.pitwall.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalInt;

/**
 * Janela de pit provável: modelo simples e explicável.
 *
 * <p>Com degradação {@code d} s/volta, um pneu de idade {@code a} já custou, em relação a um pneu novo,
 * {@code d × (1 + 2 + … + a) = d × a × (a + 1) / 2} segundos. Quando essa perda acumulada passa do custo
 * de um pit stop, parar já compensa: a janela está aberta.
 */
public final class PitWindow {

	/** Custo de um pit stop quando ainda não houve nenhum na corrida (segundos no pit lane). */
	public static final double DEFAULT_PIT_LOSS = 22.0;

	/** Paradas mais longas que isso (problema, punição, reparo) não representam o custo normal. */
	static final double MAX_NORMAL_PIT = 30.0;

	private static final int HORIZON = 80;

	private PitWindow() {
	}

	/**
	 * @return voltas até a janela abrir ({@code 0} = já aberta); vazio se não há degradação mensurável
	 */
	public static OptionalInt lapsUntilOpen(OptionalDouble degradation, Integer tyreAge, double pitLoss) {
		if (degradation.isEmpty() || tyreAge == null || degradation.getAsDouble() <= 0.005) {
			return OptionalInt.empty();
		}
		double d = degradation.getAsDouble();
		for (int k = 0; k <= HORIZON; k++) {
			int age = tyreAge + k;
			if (d * age * (age + 1) / 2 >= pitLoss) {
				return OptionalInt.of(k);
			}
		}
		return OptionalInt.empty();
	}

	/** Custo de um pit stop nesta corrida: mediana do tempo no pit lane das paradas normais já vistas. */
	public static double pitLoss(List<Double> pitLaneSeconds) {
		List<Double> normal = new ArrayList<>(pitLaneSeconds.stream().filter(s -> s > 10 && s <= MAX_NORMAL_PIT).toList());
		if (normal.isEmpty()) {
			return DEFAULT_PIT_LOSS;
		}
		Collections.sort(normal);
		int n = normal.size();
		return n % 2 == 1 ? normal.get(n / 2) : (normal.get(n / 2 - 1) + normal.get(n / 2)) / 2;
	}

}
