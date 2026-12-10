package dev.arthur.pitwall.ingestion.openf1;

import java.math.BigDecimal;
import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record OpenF1Weather(
		@JsonProperty("session_key") int sessionKey,
		Instant date,
		@JsonProperty("air_temperature") BigDecimal airTemperature,
		@JsonProperty("track_temperature") BigDecimal trackTemperature,
		BigDecimal humidity,
		BigDecimal pressure,
		/** A API manda 0 ou 1. */
		Integer rainfall,
		@JsonProperty("wind_speed") BigDecimal windSpeed,
		@JsonProperty("wind_direction") Integer windDirection) {
}
