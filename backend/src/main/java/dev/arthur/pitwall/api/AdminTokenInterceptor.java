package dev.arthur.pitwall.api;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.springframework.web.servlet.HandlerInterceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Protege {@code /api/admin/**} com um token fixo no header {@code X-Admin-Token}.
 *
 * <p>Suficiente para um projeto com um único administrador. Falha fechada: sem token configurado,
 * as rotas ficam desabilitadas em vez de abertas. A comparação usa {@link MessageDigest#isEqual},
 * que leva o mesmo tempo para qualquer valor errado e não deixa adivinhar o token pelo tempo de resposta.
 */
class AdminTokenInterceptor implements HandlerInterceptor {

	static final String HEADER = "X-Admin-Token";

	private final AdminProperties properties;

	AdminTokenInterceptor(AdminProperties properties) {
		this.properties = properties;
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		if (!properties.enabled()) {
			throw new AdminAccessException.Disabled();
		}
		String provided = request.getHeader(HEADER);
		if (provided == null || !MessageDigest.isEqual(provided.getBytes(StandardCharsets.UTF_8),
				properties.token().getBytes(StandardCharsets.UTF_8))) {
			throw new AdminAccessException.InvalidToken();
		}
		return true;
	}

}
