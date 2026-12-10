package dev.arthur.pitwall.ingestion;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Intervalo semiaberto {@code [start, end)}.
 */
public record TimeWindow(Instant start, Instant end) {

	public TimeWindow {
		if (!end.isAfter(start)) {
			throw new IllegalArgumentException("end deve ser depois de start");
		}
	}

	/**
	 * Divide {@code [from, to)} em janelas consecutivas de {@code size}; a última pode ser menor.
	 * Retorna lista vazia quando {@code from} não é anterior a {@code to}.
	 */
	public static List<TimeWindow> split(Instant from, Instant to, Duration size) {
		if (size.isZero() || size.isNegative()) {
			throw new IllegalArgumentException("size deve ser positivo");
		}
		List<TimeWindow> windows = new ArrayList<>();
		Instant cursor = from;
		while (cursor.isBefore(to)) {
			Instant next = cursor.plus(size);
			Instant end = next.isAfter(to) ? to : next;
			windows.add(new TimeWindow(cursor, end));
			cursor = end;
		}
		return windows;
	}

}
