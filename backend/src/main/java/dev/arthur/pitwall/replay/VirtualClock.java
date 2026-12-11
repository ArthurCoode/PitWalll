package dev.arthur.pitwall.replay;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;

/**
 * Relógio virtual de uma sala de replay:
 *
 * <pre>
 * tempo_virtual = âncora_virtual + (agora_real - âncora_real) × velocidade
 * </pre>
 *
 * <p>Toda mudança (play, pause, velocidade) "rebaseia" as âncoras no instante atual. Assim, trocar a
 * velocidade no meio do replay não faz o tempo virtual pular: ele continua de onde estava, só que
 * passando mais rápido ou mais devagar.
 *
 * <p>Thread-safe: comandos chegam por requisições HTTP enquanto o loop da sala lê o tempo.
 */
public final class VirtualClock {

	public static final Set<Integer> ALLOWED_SPEEDS = Set.of(1, 2, 5, 10);

	private final Clock realClock;

	private Instant virtualAnchor;

	private Instant realAnchor;

	private int speed;

	private boolean playing;

	public VirtualClock(Clock realClock, Instant virtualStart, int speed) {
		this.realClock = realClock;
		this.virtualAnchor = virtualStart;
		this.realAnchor = realClock.instant();
		this.speed = validate(speed);
		this.playing = false;
	}

	public synchronized Instant now() {
		if (!playing) {
			return virtualAnchor;
		}
		Duration realElapsed = Duration.between(realAnchor, realClock.instant());
		return virtualAnchor.plus(realElapsed.multipliedBy(speed));
	}

	public synchronized void play() {
		if (!playing) {
			realAnchor = realClock.instant();
			playing = true;
		}
	}

	public synchronized void pause() {
		if (playing) {
			virtualAnchor = now();
			playing = false;
		}
	}

	/** Põe o relógio em {@code virtualTime}, mantendo velocidade e play/pause (SEEK). */
	public synchronized void seek(Instant virtualTime) {
		virtualAnchor = virtualTime;
		realAnchor = realClock.instant();
	}

	public synchronized void setSpeed(int newSpeed) {
		validate(newSpeed);
		virtualAnchor = now();
		realAnchor = realClock.instant();
		speed = newSpeed;
	}

	public synchronized int speed() {
		return speed;
	}

	public synchronized boolean playing() {
		return playing;
	}

	private static int validate(int speed) {
		if (!ALLOWED_SPEEDS.contains(speed)) {
			throw new InvalidSpeedException(speed);
		}
		return speed;
	}

}
