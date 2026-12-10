package dev.arthur.pitwall.realtime;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * WebSocket puro, sem STOMP (ADR 0004): o protocolo é pequeno e nosso, e o navegador usa a API nativa.
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSocket
class RealtimeConfiguration implements WebSocketConfigurer {

	private final RoomSocketHandler handler;

	private final RealtimeProperties properties;

	RealtimeConfiguration(RoomSocketHandler handler, RealtimeProperties properties) {
		this.handler = handler;
		this.properties = properties;
	}

	@Override
	public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
		registry.addHandler(handler, "/ws/rooms/*")
			.setAllowedOrigins(properties.allowedOrigins().toArray(String[]::new));
	}

}
