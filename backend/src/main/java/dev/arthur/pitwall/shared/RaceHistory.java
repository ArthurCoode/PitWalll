package dev.arthur.pitwall.shared;

import java.time.Instant;
import java.util.List;

/**
 * Histórico de eventos de uma sessão, para reconstruir o estado da corrida num ponto qualquer (SEEK).
 *
 * <p>Fica em {@code shared} para o processamento não depender do replay: o replay implementa, o
 * processamento usa. Se os módulos virarem serviços, isto vira uma consulta ao banco no próprio
 * serviço de processamento.
 */
public interface RaceHistory {

	/**
	 * @param payload JSON do evento, no mesmo formato publicado no stream de eventos
	 */
	record Event(String type, Integer driverNumber, Instant ts, String payload) {
	}

	/**
	 * Estado de partida em {@code from} (último valor conhecido de cada piloto) seguido dos eventos em
	 * {@code (from, to]}, em ordem cronológica. Sem as posições no mapa: não fazem parte do estado.
	 */
	List<Event> until(int sessionKey, Instant from, Instant to);

}
