package dev.arthur.pitwall.processing;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

import dev.arthur.pitwall.domain.NeutralizationTimeline;
import dev.arthur.pitwall.domain.TyreDegradation;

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

	RaceState(int paceWindow, double fuelEffectPerLap) {
		this.paceWindow = paceWindow;
		this.degradationModel = new TyreDegradation(fuelEffectPerLap);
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
		if (lastEventId != null && event.streamId().compareTo(lastEventId) <= 0) {
			return false;
		}
		lastEventId = event.streamId();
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
		return meta;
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
		pendingMessages.add(message("RACE_CONTROL", rc));
		if (trackStatus != before) {
			pendingMessages.add(message("TRACK_STATUS", Map.of("status", trackStatus.name())));
			metricsDirty = true;
		}
	}

	private void recomputeMetrics() {
		for (DriverTracker driver : drivers.values()) {
			driver.recomputeOwnMetrics(neutralizations, paceWindow, degradationModel);
		}
		List<DriverTracker> byPosition = drivers.values()
			.stream()
			.filter(d -> d.position() != null)
			.sorted(Comparator.comparing(DriverTracker::position))
			.toList();
		DriverTracker ahead = null;
		for (DriverTracker driver : byPosition) {
			driver.recomputeRelative(ahead);
			ahead = driver;
		}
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
