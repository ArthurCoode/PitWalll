package dev.arthur.pitwall.ingestion.openf1;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record OpenF1Session(
		@JsonProperty("session_key") int sessionKey,
		@JsonProperty("meeting_key") int meetingKey,
		int year,
		@JsonProperty("circuit_short_name") String circuitShortName,
		@JsonProperty("session_name") String sessionName,
		@JsonProperty("date_start") Instant dateStart,
		@JsonProperty("date_end") Instant dateEnd) {
}
