package dev.arthur.pitwall.api;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sessions")
class SessionController {

	private final SessionCatalog catalog;

	SessionController(SessionCatalog catalog) {
		this.catalog = catalog;
	}

	/** Sessões conhecidas, mais recentes primeiro; {@code imported} diz se já dá para assistir. */
	@GetMapping
	List<SessionCatalog.SessionSummary> sessions() {
		return catalog.sessions();
	}

	@GetMapping("/{sessionKey}/track")
	SessionCatalog.Track track(@PathVariable int sessionKey) {
		return catalog.track(sessionKey)
			.orElseThrow(() -> new ResourceNotFoundException("Sem dados de posição para a sessão " + sessionKey));
	}

	@GetMapping("/{sessionKey}/drivers")
	List<SessionCatalog.DriverInfo> drivers(@PathVariable int sessionKey) {
		if (!catalog.exists(sessionKey)) {
			throw new ResourceNotFoundException("Sessão " + sessionKey + " não encontrada");
		}
		return catalog.drivers(sessionKey);
	}

}
