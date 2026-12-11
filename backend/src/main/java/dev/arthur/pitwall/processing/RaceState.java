package dev.arthur.pitwall.processing;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

import dev.arthur.pitwall.domain.NeutralizationTimeline;
import dev.arthur.pitwall.domain.PitWindow;
import dev.arthur.pitwall.domain.Retirement;
import dev.arthur.pitwall.domain.TyreDegradation;
import dev.arthur.pitwall.domain.UndercutRule;

/**
 * Estado da corrida numa sala. Recebe eventos em ordem e, ao fim de cada lote, produz as
 * mensagens de atualização: só o que mudou desde o último lote.
 *
 * <p>Não é thread-safe: cada sala tem um único consumidor, e é ele quem usa esta classe.
 */
final class RaceState {

	enum TrackStatus {
		GREEN, SAFETY_CAR, SAFETY_CAR_ENDING, VIRTUAL_SAFETY_CAR, VIRTUAL_SAFETY_CAR_ENDING, RED_FLAG, CHEQUERED
	}

	/** Mensagens geradas por um lote, ainda sem seq/epoch (quem publica numera). */
	record Batch(List<Map<String, Object>> messages, Map<Integer, Map<String, Object>> changedDrivers) {
	}

	private final Map<Integer, DriverTracker> drivers = new TreeMap<>();

	private final Map<Integer, Map<String, Object>> publishedViews = new HashMap<>();

	private final NeutralizationTimeline neutralizations = new NeutralizationTimeline();

	private final TyreDegradation degradationModel;

	private final int paceWindow;

	private TrackStatus trackStatus = TrackStatus.GREEN;

	private Map<String, Object> weather;

	private Instant virtualTime;

	private StreamId lastEventId;

	private long epoch;

	private long seq;

	/* efeitos acumulados no lote atual */
	private final Map<Instant, List<Map<String, Object>>> positionSamples = new LinkedHashMap<>();

	private final List<Map<String, Object>> pendingMessages = new ArrayList<>();

	private boolean metricsDirty;

	/* insights */
	/** Mensagens recentes de direção de prova e insights, para quem entra no meio do replay. */
	static final int FEED_SIZE = 40;

	private final Deque<Map<String, Object>> feed = new ArrayDeque<>();

	/** Chaves dos insights já emitidos: cada alerta sai uma vez (por par e stint, por exemplo). */
	private final Set<String> raisedInsights = new HashSet<>();

	private final List<Double> pitLaneTimes = new ArrayList<>();

	/**
	 * Voltas que já tinham acontecido quando a sala viu a primeira volta completada. Elas não contam
	 * contra ninguém na detecção de abandono: quem entra no meio da corrida não viu essas voltas.
	 */
	private Integer lapsBeforeObservation;

	/** Voltas previstas da corrida (nulo se desconhecido). */
	private Integer raceDistance;

	RaceState(int paceWindow, double fuelEffectPerLap) {
		this.paceWindow = paceWindow;
		this.degradationModel = new TyreDegradation(fuelEffectPerLap);
	}

	void raceDistance(Integer laps) {
		raceDistance = laps;
	}

	/** Continua a numeração de um estado já gravado (por exemplo, depois de reiniciar o consumidor). */
	void restore(long savedSeq, StreamId savedLastEventId, long savedEpoch) {
		seq = savedSeq;
		lastEventId = savedLastEventId;
		epoch = savedEpoch;
	}

	/**
	 * Aplica um evento. Retorna {@code false} se ele foi ignorado: já processado (ID não maior que o
	 * último aplicado) ou de uma época anterior (emitido antes de um SEEK).
	 */
	boolean apply(IncomingEvent event) {
		// Sem streamId = evento do histórico (reconstrução no SEEK), que não passou pelo stream.
		if (event.streamId() != null) {
			if (seen(event.streamId())) {
				return false;
			}
			lastEventId = event.streamId();
		}
		if (event.epoch() < epoch) {
			return false;
		}
		virtualTime = event.ts();
		if (event.driverNumber() == null && !"RACE_CONTROL".equals(event.type()) && !"WEATHER".equals(event.type())) {
			return true;
		}
		switch (event.type()) {
			case "POSITION" -> {
				driver(event).position(event.integer("position"));
				metricsDirty = true;
			}
			case "INTERVAL" -> {
				driver(event).interval(event.decimal("gapToLeader"), event.decimal("interval"), event.integer("lapsDown"));
				metricsDirty = true;
			}
			case "LOCATION" -> {
				// LinkedHashMap e não Map.of: a amostra pode vir com x/y nulos (buraco nos dados).
				Map<String, Object> car = new LinkedHashMap<>();
				car.put("n", event.driverNumber());
				car.put("x", event.integer("x"));
				car.put("y", event.integer("y"));
				positionSamples.computeIfAbsent(event.ts(), t -> new ArrayList<>()).add(car);
			}
			case "LAP_COMPLETED" -> {
				Double seconds = event.decimal("lapDuration");
				Integer lap = event.integer("lapNumber");
				if (seconds != null && seconds > 0 && lap != null) {
					if (lapsBeforeObservation == null) {
						lapsBeforeObservation = lap - 1;
					}
					driver(event).lapCompleted(lap, seconds, event.ts(), event.flag("isPitOutLap"));
					metricsDirty = true;
				}
			}
			case "STINT_STARTED" -> {
				driver(event).stintStarted(event.integer("stintNumber"), event.text("compound"),
						event.integer("lapStart"), event.integer("tyreAgeAtStart"));
				metricsDirty = true;
			}
			case "PIT_STOP" -> {
				driver(event).pitStop(event.integer("lapNumber"));
				Double pitLane = event.decimal("pitDuration");
				if (pitLane != null) {
					pitLaneTimes.add(pitLane);
				}
				metricsDirty = true;
			}
			case "RACE_CONTROL" -> raceControl(event);
			case "WEATHER" -> {
				weather = event.payload();
				pendingMessages.add(message("WEATHER", Map.of("weather", weather)));
			}
			default -> {
				// Tipo novo que este processador ainda não conhece: ignorado, sem derrubar o consumo.
			}
		}
		return true;
	}

	/**
	 * Fecha o lote: recalcula as métricas (se algo relevante mudou), gera os deltas por piloto e
	 * devolve as mensagens na ordem em que devem ser publicadas.
	 */
	Batch drain() {
		return drain(true);
	}

	/** Há amostras de posição esperando o próximo envio de POSITIONS. */
	boolean hasPendingPositions() {
		return !positionSamples.isEmpty();
	}

	/**
	 * @param includePositions se falso, as amostras de posição continuam acumulando para o próximo
	 *     POSITIONS (o processador limita a uma mensagem a cada 250 ms de tempo real)
	 */
	Batch drain(boolean includePositions) {
		if (metricsDirty) {
			recomputeMetrics();
			metricsDirty = false;
		}

		List<Map<String, Object>> messages = new ArrayList<>(pendingMessages);
		pendingMessages.clear();

		Map<Integer, Map<String, Object>> changedDrivers = new LinkedHashMap<>();
		for (DriverTracker driver : drivers.values()) {
			Map<String, Object> view = driver.view();
			Map<String, Object> previous = publishedViews.getOrDefault(driver.number(), Map.of());
			Map<String, Object> changes = new LinkedHashMap<>();
			view.forEach((field, value) -> {
				if (!Objects.equals(previous.get(field), value)) {
					changes.put(field, value);
				}
			});
			changes.remove("driverNumber");
			if (!changes.isEmpty()) {
				publishedViews.put(driver.number(), view);
				changedDrivers.put(driver.number(), view);
				Map<String, Object> update = new LinkedHashMap<>();
				update.put("driverNumber", driver.number());
				update.put("changes", changes);
				messages.add(message("DRIVER_UPDATE", update));
			}
		}

		if (includePositions && !positionSamples.isEmpty()) {
			List<Map<String, Object>> samples = new ArrayList<>();
			positionSamples.forEach((t, cars) -> samples.add(Map.of("t", t.toString(), "cars", cars)));
			messages.add(message("POSITIONS", Map.of("samples", samples)));
			positionSamples.clear();
		}

		for (Map<String, Object> m : messages) {
			m.put("seq", ++seq);
		}
		return new Batch(messages, changedDrivers);
	}

	/** Janela de tempo de corrida entre os recálculos durante uma reconstrução. */
	static final Duration REBUILD_STEP = Duration.ofSeconds(5);

	/**
	 * Reconstrói o estado aplicando o histórico até {@code until} (SEEK). As mensagens geradas no
	 * caminho são descartadas, mas o feed e os insights já disparados ficam: o recálculo a cada
	 * {@link #REBUILD_STEP} de corrida reproduz o que a sala teria visto tocando até ali.
	 */
	void rebuild(List<IncomingEvent> history, Instant until) {
		Instant nextDrain = null;
		for (IncomingEvent event : history) {
			if (nextDrain == null) {
				nextDrain = event.ts().plus(REBUILD_STEP);
			}
			else if (event.ts().isAfter(nextDrain)) {
				drain(false);
				nextDrain = event.ts().plus(REBUILD_STEP);
			}
			apply(event);
		}
		drain(false);
		virtualTime = until;
	}

	boolean seen(StreamId id) {
		return lastEventId != null && id.compareTo(lastEventId) <= 0;
	}

	long epoch() {
		return epoch;
	}

	long seq() {
		return seq;
	}

	/** Reserva o próximo seq (para o SNAPSHOT publicado depois de um SEEK). */
	long nextSeq() {
		return ++seq;
	}

	/** Visão de todos os pilotos. */
	List<Map<String, Object>> views() {
		return drivers.values().stream().map(DriverTracker::view).toList();
	}

	/** Visão atual de um piloto (usado nos testes e em diagnósticos). */
	Map<String, Object> view(int driverNumber) {
		DriverTracker driver = drivers.get(driverNumber);
		return driver == null ? Map.of() : driver.view();
	}

	/** Metadados gravados no hash de estado junto com os pilotos. */
	Map<String, Object> meta() {
		Map<String, Object> meta = new LinkedHashMap<>();
		meta.put("epoch", epoch);
		meta.put("seq", seq);
		meta.put("lastEventId", lastEventId == null ? null : lastEventId.toString());
		meta.put("virtualTime", virtualTime == null ? null : virtualTime.toString());
		meta.put("trackStatus", trackStatus.name());
		meta.put("weather", weather);
		meta.put("feed", new ArrayList<>(feed));
		return meta;
	}

	/** Recupera o feed gravado (o consumidor reiniciou). */
	void restoreFeed(List<Map<String, Object>> saved) {
		feed.clear();
		saved.forEach(this::addToFeed);
	}

	private void raceControl(IncomingEvent event) {
		String message = event.text("message");
		String flag = event.text("flag");
		boolean trackScope = "Track".equals(event.text("scope"));
		TrackStatus before = trackStatus;
		String upper = message == null ? "" : message.toUpperCase();

		if ("SafetyCar".equals(event.text("category"))) {
			if (upper.contains("VIRTUAL SAFETY CAR DEPLOYED")) {
				neutralizations.start(event.ts());
				trackStatus = TrackStatus.VIRTUAL_SAFETY_CAR;
			}
			else if (upper.contains("VIRTUAL SAFETY CAR ENDING")) {
				neutralizations.end(event.ts());
				trackStatus = TrackStatus.VIRTUAL_SAFETY_CAR_ENDING;
			}
			else if (upper.contains("SAFETY CAR DEPLOYED")) {
				neutralizations.start(event.ts());
				trackStatus = TrackStatus.SAFETY_CAR;
			}
			else if (upper.contains("SAFETY CAR IN THIS LAP")) {
				neutralizations.end(event.ts());
				trackStatus = TrackStatus.SAFETY_CAR_ENDING;
			}
		}
		else if ("RED".equals(flag)) {
			neutralizations.start(event.ts());
			trackStatus = TrackStatus.RED_FLAG;
		}
		else if ("CHEQUERED".equals(flag)) {
			trackStatus = TrackStatus.CHEQUERED;
		}
		else if (trackScope && ("GREEN".equals(flag) || "CLEAR".equals(flag)) && trackStatus != TrackStatus.CHEQUERED) {
			neutralizations.end(event.ts());
			trackStatus = TrackStatus.GREEN;
		}

		Map<String, Object> rc = new LinkedHashMap<>();
		rc.put("category", event.text("category"));
		rc.put("flag", flag);
		rc.put("scope", event.text("scope"));
		rc.put("driverNumber", event.driverNumber());
		rc.put("lapNumber", event.integer("lapNumber"));
		rc.put("message", message);
		Map<String, Object> rcMessage = message("RACE_CONTROL", rc);
		pendingMessages.add(rcMessage);
		addToFeed(rcMessage);
		if (trackStatus != before) {
			pendingMessages.add(message("TRACK_STATUS", Map.of("status", trackStatus.name())));
			metricsDirty = true;
		}
	}

	private void recomputeMetrics() {
		double pitLoss = PitWindow.pitLoss(pitLaneTimes);
		int leaderLaps = drivers.values().stream().mapToInt(DriverTracker::lapsCompleted).max().orElse(0);
		for (DriverTracker driver : drivers.values()) {
			driver.recomputeOwnMetrics(neutralizations, paceWindow, degradationModel, pitLoss);
			boolean retired = trackStatus != TrackStatus.CHEQUERED
					&& Retirement.retired(leaderLaps,
							Math.max(driver.lapsCompleted(), lapsBeforeObservation == null ? 0 : lapsBeforeObservation),
							driver.lapsDown());
			if (retired && !driver.retired() && raisedInsights.add("RETIREMENT:" + driver.number())) {
				insight("RETIREMENT", driver.number(), null,
						Map.of("lapsCompleted", driver.lapsCompleted()),
						"Carro " + driver.number() + " parou: sem completar voltas desde a volta " + driver.lapsCompleted());
			}
			// Na bandeirada todos param de completar voltas; quem já abandonou continua marcado.
			if (trackStatus != TrackStatus.CHEQUERED) {
				driver.retired(retired);
			}
		}
		List<DriverTracker> byPosition = drivers.values()
			.stream()
			.filter(d -> d.position() != null && !d.retired())
			.sorted(Comparator.comparing(DriverTracker::position))
			.toList();
		DriverTracker ahead = null;
		for (DriverTracker driver : byPosition) {
			driver.recomputeRelative(ahead);
			ahead = driver;
		}
		if (trackStatus == TrackStatus.GREEN) {
			strategyInsights(byPosition, pitLoss);
		}
	}

	/** Alertas de estratégia: só com bandeira verde (sob SC/VSC o jogo de pit é outro). */
	private void strategyInsights(List<DriverTracker> byPosition, double pitLoss) {
		List<UndercutRule.Car> cars = byPosition.stream()
			.map(d -> new UndercutRule.Car(d.number(), d.intervalAhead(), d.lapsDown(), d.tyreAge(), d.degradation(),
					d.pitWindow().isPresent() && d.pitWindow().getAsInt() == 0, d.lap(), d.retired()))
			.toList();
		for (UndercutRule.Threat threat : UndercutRule.threats(cars, raceDistance)) {
			DriverTracker attacker = drivers.get(threat.attacker());
			String key = "UNDERCUT:" + threat.attacker() + ":" + threat.target() + ":" + attacker.stint();
			if (raisedInsights.add(key)) {
				Map<String, Object> data = new LinkedHashMap<>();
				data.put("lap", attacker.lap());
				data.put("interval", round3(threat.interval()));
				data.put("tyreAge", threat.attackerTyreAge());
				data.put("degradation", round3(threat.attackerDegradation()));
				data.put("targetDegradation", round3(threat.targetDegradation()));
				insight("UNDERCUT_THREAT", threat.attacker(), threat.target(), data,
						"Carro " + threat.attacker() + " a " + String.format(Locale.ROOT, "%.1f", threat.interval())
								+ " s do " + threat.target() + ", pneu com " + threat.attackerTyreAge()
								+ " voltas e degradando mais: ameaça de undercut");
			}
		}
		for (DriverTracker driver : byPosition) {
			if (driver.pitWindow().isPresent() && driver.pitWindow().getAsInt() == 0
					&& raisedInsights.add("PIT_WINDOW:" + driver.number() + ":" + driver.stint())) {
				Map<String, Object> data = new LinkedHashMap<>();
				data.put("lap", driver.lap());
				data.put("tyreAge", driver.tyreAge());
				data.put("degradation", round3(driver.degradation().orElse(0)));
				data.put("pitLoss", round3(pitLoss));
				insight("PIT_WINDOW_OPEN", driver.number(), null, data, "Janela de pit aberta para o carro "
						+ driver.number() + ": o desgaste acumulado já passa do custo de uma parada");
			}
		}
	}

	private void insight(String type, int driverNumber, Integer target, Map<String, Object> data, String text) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("type", type);
		body.put("driverNumber", driverNumber);
		body.put("target", target);
		body.putAll(data);
		body.put("text", text);
		Map<String, Object> insight = message("INSIGHT", body);
		pendingMessages.add(insight);
		addToFeed(insight);
	}

	/** O mapa é o mesmo publicado, então recebe o seq na hora da numeração. */
	private void addToFeed(Map<String, Object> message) {
		feed.addLast(message);
		while (feed.size() > FEED_SIZE) {
			feed.removeFirst();
		}
	}

	private static double round3(double value) {
		return Math.round(value * 1000) / 1000.0;
	}

	private DriverTracker driver(IncomingEvent event) {
		return drivers.computeIfAbsent(event.driverNumber(), DriverTracker::new);
	}

	private Map<String, Object> message(String kind, Map<String, Object> body) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("v", 1);
		m.put("epoch", epoch);
		m.put("seq", null);
		m.put("kind", kind);
		if (virtualTime != null) {
			m.put("virtualTime", virtualTime.toString());
		}
		m.putAll(body);
		return m;
	}

}
