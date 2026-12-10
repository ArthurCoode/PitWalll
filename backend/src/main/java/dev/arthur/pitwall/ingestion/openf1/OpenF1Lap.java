package dev.arthur.pitwall.ingestion.openf1;

import java.math.BigDecimal;
import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record OpenF1Lap(
		@JsonProperty("session_key") int sessionKey,
		@JsonProperty("driver_number") int driverNumber,
		@JsonProperty("lap_number") int lapNumber,
		@JsonProperty("date_start") Instant dateStart,
		@JsonProperty("lap_duration") BigDecimal lapDuration,
		@JsonProperty("duration_sector_1") BigDecimal sector1,
		@JsonProperty("duration_sector_2") BigDecimal sector2,
		@JsonProperty("duration_sector_3") BigDecimal sector3,
		@JsonProperty("is_pit_out_lap") Boolean pitOutLap) {
}
