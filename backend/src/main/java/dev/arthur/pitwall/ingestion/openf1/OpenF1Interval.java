package dev.arthur.pitwall.ingestion.openf1;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * {@code gapToLeader} e {@code interval} chegam como número, como texto ("+1 LAP") ou nulos.
 * Por isso o tipo é {@code Object}; {@link GapValue#parse(Object)} converte.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record OpenF1Interval(
		@JsonProperty("session_key") int sessionKey,
		Instant date,
		@JsonProperty("driver_number") int driverNumber,
		@JsonProperty("gap_to_leader") Object gapToLeader,
		Object interval) {
}
