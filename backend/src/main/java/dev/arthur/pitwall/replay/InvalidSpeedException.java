package dev.arthur.pitwall.replay;

public class InvalidSpeedException extends RuntimeException {

	public InvalidSpeedException(int speed) {
		super("Velocidade " + speed + " inválida; use uma de " + VirtualClock.ALLOWED_SPEEDS.stream().sorted().toList());
	}

}
