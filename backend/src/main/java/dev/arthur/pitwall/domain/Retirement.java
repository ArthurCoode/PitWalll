package dev.arthur.pitwall.domain;

/**
 * Detecção de abandono pelas voltas: a OpenF1 nem sempre traz uma mensagem de abandono na direção de
 * prova (em Interlagos 2025 não há nenhuma).
 *
 * <p>Um piloto abandonou se o líder já completou {@link #LAPS_BEHIND} voltas a mais que ele, descontando
 * as voltas de atraso de quem levou volta. Um carro lento ou com volta de atraso continua completando
 * voltas; um carro parado, não.
 */
public final class Retirement {

	public static final int LAPS_BEHIND = 3;

	private Retirement() {
	}

	/**
	 * @param leaderLaps voltas completadas pelo líder
	 * @param driverLaps voltas completadas pelo piloto (0 se nenhuma)
	 * @param lapsDown voltas de atraso informadas pela cronometragem, se houver
	 */
	public static boolean retired(int leaderLaps, int driverLaps, Integer lapsDown) {
		if (leaderLaps < LAPS_BEHIND) {
			return false;
		}
		int expectedGap = lapsDown == null ? 0 : lapsDown;
		return leaderLaps - driverLaps - expectedGap >= LAPS_BEHIND;
	}

}
