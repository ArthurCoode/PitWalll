package dev.arthur.pitwall.ingestion.openf1;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record OpenF1Driver(
		@JsonProperty("session_key") int sessionKey,
		@JsonProperty("driver_number") int driverNumber,
		@JsonProperty("name_acronym") String nameAcronym,
		@JsonProperty("full_name") String fullName,
		@JsonProperty("team_name") String teamName,
		@JsonProperty("team_colour") String teamColour) {
}
