package dev.arthur.pitwall.replay;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param tickInterval de quanto em quanto tempo real cada sala publica os eventos pendentes
 * @param leadIn quanto antes da largada oficial o replay começa (grid, volta de apresentação)
 * @param maxStep maior trecho de tempo virtual lido do banco de uma vez; limita a memória por tick
 * @param maxRooms salas simultâneas permitidas na instância
 * @param streamMaxLength tamanho aproximado máximo de cada stream (XADD MAXLEN ~)
 */
@ConfigurationProperties("pitwall.replay")
public record ReplayProperties(
		Duration tickInterval,
		Duration leadIn,
		Duration maxStep,
		int maxRooms,
		long streamMaxLength) {
}
