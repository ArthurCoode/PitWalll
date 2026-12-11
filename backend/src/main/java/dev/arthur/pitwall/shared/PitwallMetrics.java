package dev.arthur.pitwall.shared;

/**
 * Nomes das métricas próprias (docs/plano.md, seção 9). Expostas em {@code /actuator/prometheus} com
 * os nomes convertidos pelo Micrometer (ex.: {@code pitwall_events_published_total}) e resumidas em
 * {@code /api/engineering} para a página de engenharia.
 */
public final class PitwallMetrics {

	/** Contador, com a tag {@code type}: eventos brutos publicados pelo replay. */
	public static final String EVENTS_PUBLISHED = "pitwall.events.published";

	/** Contador: eventos lidos e aplicados pelos processadores. */
	public static final String EVENTS_PROCESSED = "pitwall.events.processed";

	/** Timer: duração de cada lote do processador (aplicar + gravar no Redis). */
	public static final String PROCESSING_DURATION = "pitwall.processing.duration";

	/** Gauge: eventos que os processadores ainda não confirmaram (não entregues + pendentes de ACK). */
	public static final String CONSUMER_LAG = "pitwall.consumer.lag";

	/** Gauge: navegadores conectados por WebSocket nesta instância. */
	public static final String WS_CONNECTIONS = "pitwall.ws.connections";

	/** Gauge: salas de replay abertas nesta instância. */
	public static final String ROOMS_ACTIVE = "pitwall.rooms.active";

	private PitwallMetrics() {
	}

}
