package dev.arthur.pitwall.replay;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import dev.arthur.pitwall.shared.Sleeper;

/**
 * Uma sala de replay: um relógio virtual e um cursor sobre os eventos da sessão.
 *
 * <p>A cada {@link #tick()}, publica todos os eventos entre o cursor e o tempo virtual atual, em
 * trechos de no máximo {@code maxStep} (nunca carrega a corrida inteira na memória), e avança o cursor.
 * Pausar só congela o relógio: o próximo tick não encontra nada novo para publicar.
 */
public final class ReplayRoom {

	private static final Logger log = LoggerFactory.getLogger(ReplayRoom.class);

	public record Status(UUID id, int sessionKey, boolean playing, int speed, Instant virtualTime, long epoch,
			boolean finished) {
	}

	private final UUID id;

	private final int sessionKey;

	private final Instant end;

	private final VirtualClock clock;

	private final ReplayEventRepository events;

	private final EventPublisher publisher;

	private final Duration maxStep;

	/** Época atual. Fica em 0 até o SEEK existir; a partir daí, cada SEEK incrementa. */
	private final long epoch = 0;

	private Instant cursor;

	private volatile boolean finished;

	private boolean baselinePublished;

	public ReplayRoom(UUID id, int sessionKey, Instant start, Instant end, VirtualClock clock,
			ReplayEventRepository events, EventPublisher publisher, Duration maxStep) {
		this.id = id;
		this.sessionKey = sessionKey;
		this.end = end;
		this.clock = clock;
		this.events = events;
		this.publisher = publisher;
		this.maxStep = maxStep;
		this.cursor = start;
	}

	/**
	 * Publica os eventos pendentes até o tempo virtual atual.
	 * @return quantos eventos foram publicados
	 */
	public synchronized int tick() {
		if (finished) {
			return 0;
		}
		int published = 0;
		if (!baselinePublished) {
			List<ReplayEvent> baseline = events.findBaseline(sessionKey, epoch, cursor);
			publisher.publish(id, baseline);
			published += baseline.size();
			baselinePublished = true;
		}
		Instant target = min(clock.now(), end);
		while (cursor.isBefore(target)) {
			Instant stepEnd = min(cursor.plus(maxStep), target);
			List<ReplayEvent> batch = events.findBetween(sessionKey, epoch, cursor, stepEnd);
			publisher.publish(id, batch);
			published += batch.size();
			cursor = stepEnd;
		}
		if (!cursor.isBefore(end)) {
			finished = true;
			clock.pause();
			log.info("Replay da sala {} chegou ao fim da sessão", id);
		}
		return published;
	}

	/**
	 * Loop da sala: roda na própria virtual thread até ser interrompido.
	 */
	void run(Sleeper sleeper, Duration tickInterval) {
		MDC.put("roomId", id.toString());
		MDC.put("sessionKey", String.valueOf(sessionKey));
		try {
			while (!Thread.currentThread().isInterrupted()) {
				try {
					tick();
				}
				catch (RuntimeException e) {
					// Ex.: Redis ou banco fora do ar. A sala continua e tenta de novo no próximo tick.
					log.error("Falha no tick da sala", e);
				}
				sleeper.sleep(tickInterval);
			}
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		finally {
			MDC.clear();
		}
	}

	public void play() {
		if (!finished) {
			clock.play();
		}
	}

	public void pause() {
		clock.pause();
	}

	public void setSpeed(int speed) {
		clock.setSpeed(speed);
	}

	public Status status() {
		return new Status(id, sessionKey, clock.playing(), clock.speed(), min(clock.now(), end), epoch, finished);
	}

	public UUID id() {
		return id;
	}

	private static Instant min(Instant a, Instant b) {
		return a.isBefore(b) ? a : b;
	}

}
