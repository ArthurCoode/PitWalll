package dev.arthur.pitwall.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Períodos de corrida neutralizada (safety car, safety car virtual, bandeira vermelha).
 *
 * <p>Um período começa no anúncio ("DEPLOYED", bandeira vermelha) e termina no anúncio de fim
 * ("IN THIS LAP", "ENDING", relargada). Uma volta que encosta em qualquer período não representa o
 * ritmo real e fica fora dos cálculos.
 */
public final class NeutralizationTimeline {

	private record Period(Instant start, Instant end) {
	}

	private final List<Period> closed = new ArrayList<>();

	private Instant openSince;

	public void start(Instant at) {
		if (openSince == null) {
			openSince = at;
		}
	}

	public void end(Instant at) {
		if (openSince != null) {
			closed.add(new Period(openSince, at));
			openSince = null;
		}
	}

	public boolean active() {
		return openSince != null;
	}

	/** Se o intervalo {@code [from, to]} encosta em algum período, inclusive um ainda em aberto. */
	public boolean overlaps(Instant from, Instant to) {
		if (openSince != null && !to.isBefore(openSince)) {
			return true;
		}
		return closed.stream().anyMatch(p -> !to.isBefore(p.start()) && !from.isAfter(p.end()));
	}

}
