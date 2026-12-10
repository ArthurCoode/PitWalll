package dev.arthur.pitwall.ingestion.openf1;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record OpenF1RaceControl(
		@JsonProperty("session_key") int sessionKey,
		Instant date,
		String category,
		String flag,
		String scope,
		Integer sector,
		@JsonProperty("lap_number") Integer lapNumber,
		@JsonProperty("driver_number") Integer driverNumber,
		String message) {
}
