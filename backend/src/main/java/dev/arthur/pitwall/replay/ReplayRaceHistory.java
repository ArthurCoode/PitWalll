package dev.arthur.pitwall.replay;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import dev.arthur.pitwall.shared.RaceHistory;

/**
 * Histórico para o SEEK, com as mesmas consultas do replay: o estado reconstruído é exatamente o que
 * a sala teria se tivesse tocado até ali.
 */
@Component
class ReplayRaceHistory implements RaceHistory {

	private final ReplayEventRepository events;

	ReplayRaceHistory(ReplayEventRepository events) {
		this.events = events;
	}

	@Override
	public List<Event> until(int sessionKey, Instant from, Instant to) {
		List<Event> history = new ArrayList<>();
		for (ReplayEvent e : events.findBaseline(sessionKey, 0, from)) {
			history.add(new Event(e.type(), e.driverNumber(), e.ts(), e.payload()));
		}
		if (to.isAfter(from)) {
			for (ReplayEvent e : events.findStateEventsBetween(sessionKey, 0, from, to)) {
				history.add(new Event(e.type(), e.driverNumber(), e.ts(), e.payload()));
			}
		}
		return history;
	}

}
