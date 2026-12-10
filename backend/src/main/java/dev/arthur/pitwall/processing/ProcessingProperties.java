package dev.arthur.pitwall.processing;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param batchSize máximo de eventos lidos do stream por vez
 * @param pollInterval espera quando não há eventos novos
 * @param updatesMaxLength tamanho aproximado máximo do stream de atualizações
 * @param paceWindow quantas voltas entram no ritmo recente
 * @param fuelEffectPerLap ganho por volta pela queima de combustível, usado na degradação
 * @param positionsInterval intervalo mínimo (tempo real) entre duas mensagens POSITIONS
 */
@ConfigurationProperties("pitwall.processing")
public record ProcessingProperties(
		int batchSize,
		Duration pollInterval,
		long updatesMaxLength,
		int paceWindow,
		double fuelEffectPerLap, Duration positionsInterval) {
}
