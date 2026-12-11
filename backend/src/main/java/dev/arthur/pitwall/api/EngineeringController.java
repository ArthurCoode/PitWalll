package dev.arthur.pitwall.api;

import java.time.Clock;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.arthur.pitwall.shared.PitwallMetrics;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.distribution.ValueAtPercentile;

/**
 * Resumo das métricas para a página de engenharia, lido do próprio {@link MeterRegistry}.
 *
 * <p>Os contadores vão acumulados: a página calcula as taxas (eventos/s) pela diferença entre duas
 * leituras. Assim o servidor não guarda estado por visitante, e o Prometheus continua sendo a fonte
 * para histórico de longo prazo.
 */
@RestController
@RequestMapping("/api/engineering")
class EngineeringController {

	record Summary(String timestamp, long eventsPublished, Map<String, Long> eventsPublishedByType,
			long eventsProcessed, long consumerLag, int wsConnections, int activeRooms, long processingBatches,
			Double processingMeanMs, Double processingP95Ms, long heapUsedBytes, double uptimeSeconds) {
	}

	private final MeterRegistry metrics;

	private final Clock clock;

	EngineeringController(MeterRegistry metrics, Clock clock) {
		this.metrics = metrics;
		this.clock = clock;
	}

	@GetMapping
	Summary summary() {
		Map<String, Long> byType = new TreeMap<>();
		for (Counter counter : metrics.find(PitwallMetrics.EVENTS_PUBLISHED).counters()) {
			byType.merge(counter.getId().getTag("type"), (long) counter.count(), Long::sum);
		}
		Timer batches = metrics.find(PitwallMetrics.PROCESSING_DURATION).timer();
		Double mean = null;
		Double p95 = null;
		long count = 0;
		if (batches != null && batches.count() > 0) {
			count = batches.count();
			mean = round(batches.mean(TimeUnit.MILLISECONDS));
			for (ValueAtPercentile v : batches.takeSnapshot().percentileValues()) {
				if (v.percentile() == 0.95) {
					p95 = round(v.value(TimeUnit.MILLISECONDS));
				}
			}
		}
		double heap = metrics.find("jvm.memory.used").tag("area", "heap").gauges().stream().mapToDouble(Gauge::value).sum();
		Gauge uptime = metrics.find("process.uptime").gauge();
		return new Summary(clock.instant().toString(), byType.values().stream().mapToLong(Long::longValue).sum(), byType,
				(long) counter(PitwallMetrics.EVENTS_PROCESSED), (long) gauge(PitwallMetrics.CONSUMER_LAG),
				(int) gauge(PitwallMetrics.WS_CONNECTIONS), (int) gauge(PitwallMetrics.ROOMS_ACTIVE), count, mean, p95,
				(long) heap, uptime == null ? 0 : uptime.value());
	}

	private double counter(String name) {
		Counter counter = metrics.find(name).counter();
		return counter == null ? 0 : counter.count();
	}

	private double gauge(String name) {
		Gauge gauge = metrics.find(name).gauge();
		return gauge == null ? 0 : gauge.value();
	}

	private static double round(double value) {
		return Math.round(value * 100) / 100.0;
	}

}
