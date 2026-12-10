package dev.arthur.pitwall.realtime;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/**
 * @param allowedOrigins origens que podem abrir o WebSocket (o navegador envia o header Origin)
 * @param pollInterval espera entre leituras do stream de atualizações quando não há nada novo
 * @param statusInterval de quanto em quanto tempo o status do replay (tempo virtual) é enviado
 * @param batchSize máximo de atualizações lidas do Redis por vez
 * @param sendTimeLimit tempo máximo de um envio; acima disso o cliente lento é desconectado
 * @param sendBufferLimit mensagens acumuladas para um cliente lento antes de desconectá-lo
 */
@ConfigurationProperties("pitwall.realtime")
public record RealtimeProperties(List<String> allowedOrigins, Duration pollInterval, Duration statusInterval,
		int batchSize, Duration sendTimeLimit, DataSize sendBufferLimit) {
}
