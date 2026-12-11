package dev.arthur.pitwall.replay;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import dev.arthur.pitwall.replay.ReplayEventRepository.ReplaySession;
import dev.arthur.pitwall.shared.PitwallMetrics;
import dev.arthur.pitwall.shared.RedisKeys;
import dev.arthur.pitwall.shared.RoomLifecycle;
import dev.arthur.pitwall.shared.Sleeper;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PreDestroy;

/**
 * Cria, controla e encerra as salas de replay. Cada sala roda o próprio loop numa virtual thread.
 *
 * <p>As salas vivem só na memória desta instância (cenário da v1). Por isso, ao iniciar, os streams
 * de salas que existiam antes de uma queda são apagados: ninguém mais vai publicar nem ler neles.
 */
@Service
public class RoomService {

	private static final Logger log = LoggerFactory.getLogger(RoomService.class);

	private record RunningRoom(ReplayRoom room, Thread thread) {
	}

	private final Map<UUID, RunningRoom> rooms = new ConcurrentHashMap<>();

	private final ReplayEventRepository events;

	private final EventPublisher publisher;

	private final StringRedisTemplate redis;

	private final ReplayProperties properties;

	private final Clock clock;

	private final ApplicationEventPublisher lifecycle;

	public RoomService(ReplayEventRepository events, EventPublisher publisher, StringRedisTemplate redis,
			ReplayProperties properties, Clock clock, ApplicationEventPublisher lifecycle, MeterRegistry metrics) {
		Gauge.builder(PitwallMetrics.ROOMS_ACTIVE, rooms, Map::size).register(metrics);
		this.lifecycle = lifecycle;
		this.events = events;
		this.publisher = publisher;
		this.redis = redis;
		this.properties = properties;
		this.clock = clock;
	}

	/**
	 * Cria uma sala pausada no início do replay (largada menos o {@code leadIn}).
	 */
	public synchronized ReplayRoom.Status create(int sessionKey, int speed) {
		ReplaySession session = events.findSession(sessionKey)
			.orElseThrow(() -> new RoomExceptions.SessionNotAvailable(sessionKey, false));
		if (!session.imported()) {
			throw new RoomExceptions.SessionNotAvailable(sessionKey, true);
		}
		if (rooms.size() >= properties.maxRooms()) {
			throw new RoomExceptions.TooManyRooms(properties.maxRooms());
		}

		Instant start = session.dateStart().minus(properties.leadIn());
		ReplayRoom room = new ReplayRoom(UUID.randomUUID(), sessionKey, start, session.dateEnd(),
				new VirtualClock(clock, start, speed), events, publisher, properties.maxStep());
		Thread thread = Thread.ofVirtual()
			.name("replay-room-" + room.id())
			.start(() -> room.run(Sleeper.SYSTEM, properties.tickInterval()));
		rooms.put(room.id(), new RunningRoom(room, thread));
		lifecycle.publishEvent(new RoomLifecycle.RoomOpened(room.id(), sessionKey));
		log.info("Sala {} criada para a sessão {} ({}x)", room.id(), sessionKey, speed);
		return room.status();
	}

	public ReplayRoom.Status status(UUID id) {
		return room(id).status();
	}

	public ReplayRoom.Status play(UUID id) {
		ReplayRoom room = room(id);
		room.play();
		return room.status();
	}

	public ReplayRoom.Status pause(UUID id) {
		ReplayRoom room = room(id);
		room.pause();
		return room.status();
	}

	public ReplayRoom.Status setSpeed(UUID id, int speed) {
		ReplayRoom room = room(id);
		room.setSpeed(speed);
		return room.status();
	}

	/** SEEK para o início da volta {@code lap} do líder. */
	public ReplayRoom.Status seekToLap(UUID id, int lap) {
		ReplayRoom room = room(id);
		Instant target = events.findLapStart(room.sessionKey(), lap)
			.orElseThrow(() -> new RoomExceptions.InvalidCommand("A volta " + lap + " não existe nesta sessão"));
		room.seek(target);
		return room.status();
	}

	/** SEEK para um instante de corrida (limitado ao intervalo do replay). */
	public ReplayRoom.Status seekTo(UUID id, Instant target) {
		ReplayRoom room = room(id);
		room.seek(target);
		return room.status();
	}

	/** Comando do contrato: {@code {"cmd": "SEEK", "lap": 40}} ou {@code {"cmd": "SEEK", "at": "..."}}. */
	public record Command(String cmd, Integer value, Integer lap, Instant at) {

		public Command(String cmd, Integer value) {
			this(cmd, value, null, null);
		}

	}

	public ReplayRoom.Status execute(UUID id, String cmd, Integer value) {
		return execute(id, new Command(cmd, value));
	}

	/**
	 * Executa um comando do contrato ({@code PLAY}, {@code PAUSE}, {@code SPEED}, {@code SEEK}). É a
	 * mesma regra para o REST e para o WebSocket.
	 */
	public ReplayRoom.Status execute(UUID id, Command command) {
		String cmd = command.cmd();
		Integer value = command.value();
		return switch (cmd == null ? "" : cmd) {
			case "PLAY" -> play(id);
			case "PAUSE" -> pause(id);
			case "SPEED" -> {
				if (value == null) {
					throw new RoomExceptions.InvalidCommand("SPEED exige o campo value");
				}
				yield setSpeed(id, value);
			}
			case "SEEK" -> {
				if (command.lap() != null) {
					yield seekToLap(id, command.lap());
				}
				if (command.at() != null) {
					yield seekTo(id, command.at());
				}
				throw new RoomExceptions.InvalidCommand("SEEK exige o campo lap ou at");
			}
			case "FOCUS" -> throw new RoomExceptions.InvalidCommand(cmd + " ainda não é suportado");
			default -> throw new RoomExceptions.InvalidCommand("Comando desconhecido: " + cmd);
		};
	}

	public Collection<ReplayRoom.Status> list() {
		return rooms.values().stream().map(r -> r.room().status()).toList();
	}

	/**
	 * Para o loop, espera a thread terminar e só então apaga o stream. Na ordem inversa, um último
	 * XADD do loop poderia recriar o stream logo depois de apagado.
	 */
	public void close(UUID id) {
		RunningRoom running = rooms.remove(id);
		if (running == null) {
			throw new RoomExceptions.RoomNotFound(id);
		}
		lifecycle.publishEvent(new RoomLifecycle.RoomClosed(id));
		stop(running);
		log.info("Sala {} encerrada", id);
	}

	@PreDestroy
	void closeAll() {
		// No desligamento não publicamos RoomClosed: o contexto já está fechando, e os processadores
		// param no próprio @PreDestroy.
		rooms.values().forEach(this::stop);
		rooms.clear();
	}

	@EventListener(ApplicationReadyEvent.class)
	void discardOrphanRoomKeys() {
		Set<String> orphans = new HashSet<>();
		for (String prefix : RedisKeys.ROOM_PREFIXES) {
			try (var keys = redis.scan(ScanOptions.scanOptions().match(prefix + "*").count(100).build())) {
				keys.forEachRemaining(orphans::add);
			}
		}
		if (!orphans.isEmpty()) {
			redis.delete(orphans);
			log.info("{} chaves de salas antigas apagadas", orphans.size());
		}
	}

	private void stop(RunningRoom running) {
		running.thread().interrupt();
		try {
			running.thread().join(properties.tickInterval().multipliedBy(20));
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		publisher.discard(running.room().id());
	}

	private ReplayRoom room(UUID id) {
		RunningRoom running = rooms.get(id);
		if (running == null) {
			throw new RoomExceptions.RoomNotFound(id);
		}
		return running.room();
	}

}
