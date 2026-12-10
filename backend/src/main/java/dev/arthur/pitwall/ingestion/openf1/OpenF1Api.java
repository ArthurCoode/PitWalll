package dev.arthur.pitwall.ingestion.openf1;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Porta de acesso aos dados da OpenF1. O importador depende desta interface, não do cliente HTTP:
 * nos testes ela é trocada por uma implementação em memória.
 *
 * <p>Endpoints com janela de tempo usam intervalo semiaberto {@code [from, to)}: janelas
 * consecutivas não se sobrepõem nem deixam buracos.
 */
public interface OpenF1Api {

	Optional<OpenF1Session> session(int sessionKey);

	List<OpenF1Driver> drivers(int sessionKey);

	List<OpenF1Lap> laps(int sessionKey);

	List<OpenF1Stint> stints(int sessionKey);

	List<OpenF1Pit> pits(int sessionKey);

	List<OpenF1RaceControl> raceControl(int sessionKey);

	List<OpenF1Weather> weather(int sessionKey);

	List<OpenF1Position> positions(int sessionKey);

	List<OpenF1Interval> intervals(int sessionKey, Instant from, Instant to);

	List<OpenF1Location> locations(int sessionKey, Instant from, Instant to);

	List<OpenF1CarData> carData(int sessionKey, Instant from, Instant to);

}
