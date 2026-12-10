package dev.arthur.pitwall.ingestion.openf1;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record OpenF1CarData(
		@JsonProperty("session_key") int sessionKey,
		Instant date,
		@JsonProperty("driver_number") int driverNumber,
		Integer speed,
		Integer rpm,
		@JsonProperty("n_gear") Integer nGear,
		Integer throttle,
		Integer brake,
		Integer drs) {
}
