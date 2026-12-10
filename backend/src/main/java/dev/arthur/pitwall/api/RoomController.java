package dev.arthur.pitwall.api;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import dev.arthur.pitwall.processing.RaceStateStore;
import dev.arthur.pitwall.replay.ReplayRoom;
import dev.arthur.pitwall.replay.RoomService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * Salas de replay. Os comandos por REST servem para depuração e para quem não usa WebSocket;
 * o gateway WebSocket repassa os mesmos comandos para o mesmo {@link RoomService}.
 */
@RestController
@RequestMapping("/api/rooms")
class RoomController {

	record CreateRoomRequest(@NotNull @Positive Integer sessionKey, Integer speed) {
	}

	/** Mesmo formato dos comandos do cliente no contrato (docs/plano.md, seção 5). */
	record CommandRequest(@NotBlank String cmd, Integer value) {
	}

	private final RoomService rooms;

	private final RaceStateStore raceState;

	RoomController(RoomService rooms, RaceStateStore raceState) {
		this.rooms = rooms;
		this.raceState = raceState;
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	ReplayRoom.Status create(@Valid @RequestBody CreateRoomRequest request) {
		return rooms.create(request.sessionKey(), request.speed() == null ? 1 : request.speed());
	}

	@GetMapping
	Collection<ReplayRoom.Status> list() {
		return rooms.list();
	}

	@GetMapping("/{id}")
	ReplayRoom.Status get(@PathVariable UUID id) {
		return rooms.status(id);
	}

	/**
	 * Snapshot do estado da corrida (mesmo formato da mensagem SNAPSHOT do WebSocket).
	 * Antes do primeiro evento processado, devolve 404.
	 */
	@GetMapping("/{id}/state")
	Map<String, Object> state(@PathVariable UUID id) {
		rooms.status(id);
		return raceState.snapshot(id)
			.orElseThrow(() -> new ResourceNotFoundException("A sala " + id + " ainda não tem estado processado"));
	}

	@PostMapping("/{id}/commands")
	ReplayRoom.Status command(@PathVariable UUID id, @Valid @RequestBody CommandRequest request) {
		return switch (request.cmd()) {
			case "PLAY" -> rooms.play(id);
			case "PAUSE" -> rooms.pause(id);
			case "SPEED" -> {
				if (request.value() == null) {
					throw new InvalidCommandException("SPEED exige o campo value");
				}
				yield rooms.setSpeed(id, request.value());
			}
			case "SEEK", "FOCUS" -> throw new InvalidCommandException(request.cmd() + " ainda não é suportado");
			default -> throw new InvalidCommandException("Comando desconhecido: " + request.cmd());
		};
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void close(@PathVariable UUID id) {
		rooms.close(id);
	}

}
