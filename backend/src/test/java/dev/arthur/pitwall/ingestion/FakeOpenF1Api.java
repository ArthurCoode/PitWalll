package dev.arthur.pitwall.ingestion;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;
import java.util.function.Function;

import dev.arthur.pitwall.ingestion.openf1.OpenF1Api;
import dev.arthur.pitwall.ingestion.openf1.OpenF1CarData;
import dev.arthur.pitwall.ingestion.openf1.OpenF1Driver;
import dev.arthur.pitwall.ingestion.openf1.OpenF1Exception;
import dev.arthur.pitwall.ingestion.openf1.OpenF1Interval;
import dev.arthur.pitwall.ingestion.openf1.OpenF1Lap;
import dev.arthur.pitwall.ingestion.openf1.OpenF1Location;
import dev.arthur.pitwall.ingestion.openf1.OpenF1Pit;
import dev.arthur.pitwall.ingestion.openf1.OpenF1Position;
import dev.arthur.pitwall.ingestion.openf1.OpenF1RaceControl;
import dev.arthur.pitwall.ingestion.openf1.OpenF1Session;
import dev.arthur.pitwall.ingestion.openf1.OpenF1Stint;
import dev.arthur.pitwall.ingestion.openf1.OpenF1Weather;

/**
 * OpenF1 em memória e determinística. Gera dados para qualquer sessão (exceto {@link #MISSING_SESSION}),
 * registra as chamadas e permite injetar uma falha numa janela específica.
 *
 * <p>Com as margens padrão (60 min antes, 30 min depois), o import cobre de 11:00 a 13:30.
 */
public class FakeOpenF1Api implements OpenF1Api {

	public static final int MISSING_SESSION = 404_404;

	public static final Instant SESSION_START = Instant.parse("2025-01-01T12:00:00Z");

	public static final Instant RANGE_START = SESSION_START.minus(Duration.ofMinutes(60));

	public static final Instant RANGE_END = SESSION_START.plus(Duration.ofMinutes(90));

	static final List<Integer> DRIVERS = List.of(1, 4, 16);

	static final Duration SAMPLE_EVERY = Duration.ofSeconds(30);

	/** Amostras de cada endpoint com janela, somando todos os pilotos, em todo o intervalo importado. */
	public static final long ROWS_PER_WINDOWED_ENDPOINT = Duration.between(RANGE_START, RANGE_END).dividedBy(SAMPLE_EVERY)
			* DRIVERS.size();

	private final List<String> calls = new CopyOnWriteArrayList<>();

	private final Set<String> failOnce = ConcurrentHashMap.newKeySet();

	public void failOnce(String endpoint, int sessionKey, Instant windowStart) {
		failOnce.add(key(endpoint, sessionKey, windowStart));
	}

	/** Chamadas feitas para a sessão, no formato {@code endpoint} ou {@code endpoint@inicioDaJanela}. */
	public List<String> calls(int sessionKey) {
		String prefix = sessionKey + ":";
		return calls.stream().filter(c -> c.startsWith(prefix)).map(c -> c.substring(prefix.length())).toList();
	}

	public void clearCalls() {
		calls.clear();
	}

	@Override
	public Optional<OpenF1Session> session(int sessionKey) {
		calls.add(sessionKey + ":sessions");
		if (sessionKey == MISSING_SESSION) {
			return Optional.empty();
		}
		return Optional.of(new OpenF1Session(sessionKey, 1, 2025, "Teste", "Race", SESSION_START,
				SESSION_START.plus(Duration.ofHours(1))));
	}

	@Override
	public List<OpenF1Driver> drivers(int sk) {
		record("drivers", sk);
		return DRIVERS.stream().map(n -> new OpenF1Driver(sk, n, "D" + n, "Piloto " + n, "Equipe", "FFFFFF")).toList();
	}

	@Override
	public List<OpenF1Lap> laps(int sk) {
		record("laps", sk);
		List<OpenF1Lap> laps = new ArrayList<>();
		for (int driver : DRIVERS) {
			for (int lap = 1; lap <= 3; lap++) {
				laps.add(new OpenF1Lap(sk, driver, lap, SESSION_START.plus(Duration.ofMinutes(2L * lap)),
						new BigDecimal("75.123"), new BigDecimal("19.1"), new BigDecimal("38.9"), new BigDecimal("17.1"),
						lap == 1));
			}
		}
		return laps;
	}

	@Override
	public List<OpenF1Stint> stints(int sk) {
		record("stints", sk);
		return DRIVERS.stream().map(n -> new OpenF1Stint(sk, n, 1, "MEDIUM", 1, 3, 0)).toList();
	}

	@Override
	public List<OpenF1Pit> pits(int sk) {
		record("pit", sk);
		return List.of(new OpenF1Pit(sk, 1, 2, SESSION_START.plus(Duration.ofMinutes(4)), new BigDecimal("22.5"),
				new BigDecimal("2.4")));
	}

	@Override
	public List<OpenF1RaceControl> raceControl(int sk) {
		record("race_control", sk);
		return List.of(
				new OpenF1RaceControl(sk, SESSION_START, "Flag", "GREEN", "Track", null, 1, null, "GREEN LIGHT"),
				new OpenF1RaceControl(sk, SESSION_START.plus(Duration.ofMinutes(5)), "SafetyCar", null, "Track", null, 3,
						null, "SAFETY CAR DEPLOYED"));
	}

	@Override
	public List<OpenF1Weather> weather(int sk) {
		record("weather", sk);
		return samples(RANGE_START, RANGE_END, Duration.ofMinutes(10), t -> new OpenF1Weather(sk, t,
				new BigDecimal("20.5"), new BigDecimal("35.0"), new BigDecimal("60"), new BigDecimal("930.1"), 0,
				new BigDecimal("1.2"), 90));
	}

	@Override
	public List<OpenF1Position> positions(int sk) {
		record("position", sk);
		// Como na OpenF1: o grid é registrado bem antes da largada (fora da janela do replay) e
		// volta a aparecer quando a corrida começa.
		List<OpenF1Position> rows = new ArrayList<>();
		for (Instant t : List.of(RANGE_START, SESSION_START)) {
			for (int i = 0; i < DRIVERS.size(); i++) {
				rows.add(new OpenF1Position(sk, t, DRIVERS.get(i), i + 1));
			}
		}
		return rows;
	}

	@Override
	public List<OpenF1Interval> intervals(int sk, Instant from, Instant to) {
		recordWindow("intervals", sk, from);
		return perDriver(from, to, (t, n) -> new OpenF1Interval(sk, t, n, n == 16 ? "+1 LAP" : 1.5, 0.8));
	}

	@Override
	public List<OpenF1Location> locations(int sk, Instant from, Instant to) {
		recordWindow("location", sk, from);
		return perDriver(from, to, (t, n) -> new OpenF1Location(sk, t, n, 100 * n, -50 * n, 7));
	}

	@Override
	public List<OpenF1CarData> carData(int sk, Instant from, Instant to) {
		recordWindow("car_data", sk, from);
		return perDriver(from, to, (t, n) -> new OpenF1CarData(sk, t, n, 300, 11000, 8, 100, 0, null));
	}

	private void record(String endpoint, int sk) {
		calls.add(sk + ":" + endpoint);
	}

	private void recordWindow(String endpoint, int sk, Instant from) {
		calls.add(sk + ":" + endpoint + "@" + from);
		if (failOnce.remove(key(endpoint, sk, from))) {
			throw new OpenF1Exception("Falha simulada em " + endpoint + "@" + from, null);
		}
	}

	private static String key(String endpoint, int sk, Instant from) {
		return sk + ":" + endpoint + "@" + from;
	}

	private static <T> List<T> perDriver(Instant from, Instant to, BiFunction<Instant, Integer, T> row) {
		List<T> rows = new ArrayList<>();
		for (Instant t : instants(from, to, SAMPLE_EVERY)) {
			for (int driver : DRIVERS) {
				rows.add(row.apply(t, driver));
			}
		}
		return rows;
	}

	private static <T> List<T> samples(Instant from, Instant to, Duration step, Function<Instant, T> row) {
		return instants(from, to, step).stream().map(row).toList();
	}

	/** Instantes alinhados a {@code step} (contados desde RANGE_START) dentro de {@code [from, to)}. */
	private static List<Instant> instants(Instant from, Instant to, Duration step) {
		List<Instant> result = new ArrayList<>();
		Instant start = from.isBefore(RANGE_START) ? RANGE_START : from;
		long offset = Duration.between(RANGE_START, start).toNanos();
		long stepNanos = step.toNanos();
		long aligned = ((offset + stepNanos - 1) / stepNanos) * stepNanos;
		for (Instant t = RANGE_START.plusNanos(aligned); t.isBefore(to) && t.isBefore(RANGE_END); t = t.plus(step)) {
			result.add(t);
		}
		return result;
	}

}
