package dev.arthur.pitwall.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.OptionalDouble;

/**
 * Ameaça de undercut: o carro de trás ganharia parando antes do da frente.
 *
 * <p>Regra (docs/plano.md, seção 4.3), calibrada contra Interlagos 2025:
 * <ul>
 * <li>o carro de trás está a até {@link #MAX_INTERVAL} s, na mesma volta;</li>
 * <li>o pneu dele tem pelo menos {@link #MIN_TYRE_AGE} voltas e a janela de pit dele já abriu;</li>
 * <li>ele degrada pelo menos {@link #MIN_DEGRADATION} s/volta, e {@link #MIN_DEGRADATION_GAP} a mais
 * que o da frente (diferenças menores são ruído; degradação negativa não é desgaste);</li>
 * <li>faltam pelo menos {@link #MIN_LAPS_REMAINING} voltas: perto do fim, ninguém para para atacar.</li>
 * </ul>
 * A OpenF1 não informa quais jogos de pneu cada piloto ainda tem, então a regra usa só o que os dados
 * mostram.
 */
public final class UndercutRule {

	public static final double MAX_INTERVAL = 3.0;

	public static final int MIN_TYRE_AGE = 10;

	public static final double MIN_DEGRADATION = 0.03;

	public static final double MIN_DEGRADATION_GAP = 0.03;

	public static final int MIN_LAPS_REMAINING = 10;

	/** Visão mínima de um carro para a regra, em ordem de posição. */
	public record Car(int number, Double interval, Integer lapsDown, Integer tyreAge, OptionalDouble degradation,
			boolean pitWindowOpen, Integer lap, boolean retired) {
	}

	public record Threat(int attacker, int target, double interval, int attackerTyreAge, double attackerDegradation,
			double targetDegradation) {
	}

	private UndercutRule() {
	}

	/**
	 * @param raceDistance voltas previstas da corrida; nulo = desconhecido (a condição de fim é ignorada)
	 */
	public static List<Threat> threats(List<Car> byPosition, Integer raceDistance) {
		List<Threat> threats = new ArrayList<>();
		for (int i = 1; i < byPosition.size(); i++) {
			Car ahead = byPosition.get(i - 1);
			Car behind = byPosition.get(i);
			if (ahead.retired() || behind.retired() || !Objects.equals(ahead.lapsDown(), behind.lapsDown())) {
				continue;
			}
			if (behind.interval() == null || behind.interval() <= 0 || behind.interval() > MAX_INTERVAL) {
				continue;
			}
			if (behind.tyreAge() == null || behind.tyreAge() < MIN_TYRE_AGE || !behind.pitWindowOpen()) {
				continue;
			}
			if (raceDistance != null && behind.lap() != null && raceDistance - behind.lap() < MIN_LAPS_REMAINING) {
				continue;
			}
			if (behind.degradation().isEmpty() || ahead.degradation().isEmpty()) {
				continue;
			}
			double attacker = behind.degradation().getAsDouble();
			double target = ahead.degradation().getAsDouble();
			if (attacker >= MIN_DEGRADATION && attacker - target >= MIN_DEGRADATION_GAP) {
				threats.add(new Threat(behind.number(), ahead.number(), behind.interval(), behind.tyreAge(), attacker,
						target));
			}
		}
		return threats;
	}

}
