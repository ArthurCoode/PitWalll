package dev.arthur.pitwall.ingestion;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("pitwall.ingestion")
public record IngestionProperties(
		Duration windowSize,
		Duration marginBeforeStart,
		Duration marginAfterEnd,
		int batchSize) {
}
