package dev.arthur.pitwall.api;

import java.time.Instant;
import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sessions")
class SessionController {

	private static final Instant END_OF_TIME = Instant.parse("9999-12-31T00:00:00Z");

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

	/** Voltas de um piloto até {@code until} (tempo virtual da sala); sem {@code until}, todas. */
	@GetMapping("/{sessionKey}/laps")
	List<SessionCatalog.LapInfo> laps(@PathVariable int sessionKey, @RequestParam int driver,
			@RequestParam(required = false) Instant until) {
		if (!catalog.exists(sessionKey)) {
			throw new ResourceNotFoundException("Sessão " + sessionKey + " não encontrada");
		}
		return catalog.laps(sessionKey, driver, orEnd(until));
	}

	/**
	 * Telemetria de uma volta já completada até {@code until}. Uma volta que ainda não terminou no tempo
	 * virtual da sala responde 404, como se não existisse.
	 */
	@GetMapping("/{sessionKey}/telemetry")
	SessionCatalog.LapTelemetry telemetry(@PathVariable int sessionKey, @RequestParam int driver,
			@RequestParam int lap, @RequestParam(required = false) Instant until) {
		return catalog.telemetry(sessionKey, driver, lap, orEnd(until))
			.orElseThrow(() -> new ResourceNotFoundException(
					"Volta " + lap + " do carro " + driver + " não disponível na sessão " + sessionKey));
	}

	/** Stints de todos os pilotos até {@code until}, para o gráfico de estratégia. */
	@GetMapping("/{sessionKey}/strategy")
	List<SessionCatalog.StintBar> strategy(@PathVariable int sessionKey,
			@RequestParam(required = false) Instant until) {
		if (!catalog.exists(sessionKey)) {
			throw new ResourceNotFoundException("Sessão " + sessionKey + " não encontrada");
		}
		return catalog.strategy(sessionKey, orEnd(until));
	}

	/** Gap para o líder volta a volta, de todos os pilotos, até {@code until}. */
	@GetMapping("/{sessionKey}/gaps")
	List<SessionCatalog.GapPoint> gaps(@PathVariable int sessionKey, @RequestParam(required = false) Instant until) {
		requireSession(sessionKey);
		return catalog.gaps(sessionKey, orEnd(until));
	}

	/** Setores da última volta de cada piloto e os melhores até {@code until}. */
	@GetMapping("/{sessionKey}/sectors")
	List<SessionCatalog.SectorTimes> sectors(@PathVariable int sessionKey,
			@RequestParam(required = false) Instant until) {
		requireSession(sessionKey);
		return catalog.sectors(sessionKey, orEnd(until));
	}

	/** Perda estimada de uma parada, das paradas concluídas até {@code until}. */
	@GetMapping("/{sessionKey}/pit-loss")
	SessionCatalog.PitLossEstimate pitLoss(@PathVariable int sessionKey,
			@RequestParam(required = false) Instant until) {
		requireSession(sessionKey);
		return catalog.pitLoss(sessionKey, orEnd(until));
	}

	private void requireSession(int sessionKey) {
		if (!catalog.exists(sessionKey)) {
			throw new ResourceNotFoundException("Sessão " + sessionKey + " não encontrada");
		}
	}

	private static Instant orEnd(Instant until) {
		return until == null ? END_OF_TIME : until;
	}

	@GetMapping("/{sessionKey}/drivers")
	List<SessionCatalog.DriverInfo> drivers(@PathVariable int sessionKey) {
		if (!catalog.exists(sessionKey)) {
			throw new ResourceNotFoundException("Sessão " + sessionKey + " não encontrada");
		}
		return catalog.drivers(sessionKey);
	}

}
