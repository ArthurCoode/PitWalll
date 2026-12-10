package dev.arthur.pitwall.ingestion.openf1;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record OpenF1Stint(
		@JsonProperty("session_key") int sessionKey,
		@JsonProperty("driver_number") int driverNumber,
		@JsonProperty("stint_number") int stintNumber,
		String compound,
		@JsonProperty("lap_start") Integer lapStart,
		@JsonProperty("lap_end") Integer lapEnd,
		@JsonProperty("tyre_age_at_start") Integer tyreAgeAtStart) {
}
