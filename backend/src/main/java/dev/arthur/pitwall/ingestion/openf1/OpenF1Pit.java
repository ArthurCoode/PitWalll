package dev.arthur.pitwall.ingestion.openf1;

import java.math.BigDecimal;
import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record OpenF1Pit(
		@JsonProperty("session_key") int sessionKey,
		@JsonProperty("driver_number") int driverNumber,
		@JsonProperty("lap_number") int lapNumber,
		Instant date,
		@JsonProperty("pit_duration") BigDecimal pitDuration,
		@JsonProperty("stop_duration") BigDecimal stopDuration) {
}
