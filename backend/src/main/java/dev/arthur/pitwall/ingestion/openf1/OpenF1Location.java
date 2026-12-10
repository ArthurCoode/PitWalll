package dev.arthur.pitwall.ingestion.openf1;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record OpenF1Location(
		@JsonProperty("session_key") int sessionKey,
		Instant date,
		@JsonProperty("driver_number") int driverNumber,
		Integer x,
		Integer y,
		Integer z) {
}
