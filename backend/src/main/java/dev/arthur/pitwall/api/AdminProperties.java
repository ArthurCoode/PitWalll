package dev.arthur.pitwall.api;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param token valor esperado no header {@code X-Admin-Token}; vazio desabilita as rotas de admin
 */
@ConfigurationProperties("pitwall.admin")
public record AdminProperties(String token) {

	public boolean enabled() {
		return token != null && !token.isBlank();
	}

}
