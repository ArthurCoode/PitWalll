package dev.arthur.pitwall.ingestion.openf1;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("pitwall.openf1")
public record OpenF1Properties(
		String baseUrl,
		int requestsPerSecond,
		int requestsPerMinute,
		int maxRetries,
		Duration initialBackoff,
		Duration maxBackoff,
		Duration connectTimeout,
		Duration readTimeout) {
}
