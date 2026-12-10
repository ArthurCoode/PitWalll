package dev.arthur.pitwall.ingestion.openf1;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import dev.arthur.pitwall.ingestion.ImportInterruptedException;
import dev.arthur.pitwall.shared.Sleeper;

/**
 * Cliente HTTP da OpenF1 (adapter da porta {@link OpenF1Api}).
 *
 * <p>Cada requisição passa pelo {@link RateLimiter}. Erros temporários (429, 5xx, falha de rede ou timeout)
 * são repetidos com backoff exponencial, respeitando o header {@code Retry-After} quando presente.
 * Os demais erros 4xx falham na hora, porque repetir não resolveria.
 *
 * <p>A OpenF1 responde 404 com {@code "No results found."} quando a consulta não tem dados
 * (por exemplo, piloto sem pit stop). Isso é tratado como lista vazia, não como erro.
 */
public class OpenF1Client implements OpenF1Api {

	private static final Logger log = LoggerFactory.getLogger(OpenF1Client.class);

	private static final String NO_RESULTS = "No results found";

	private final RestClient http;

	private final RateLimiter rateLimiter;

	private final RetryPolicy retryPolicy;

	private final Sleeper sleeper;

	public OpenF1Client(RestClient http, RateLimiter rateLimiter, RetryPolicy retryPolicy, Sleeper sleeper) {
		this.http = http;
		this.rateLimiter = rateLimiter;
		this.retryPolicy = retryPolicy;
		this.sleeper = sleeper;
	}

	@Override
	public Optional<OpenF1Session> session(int sessionKey) {
		return fetch("/sessions", OpenF1Session[].class, bySession(sessionKey)).stream().findFirst();
	}

	@Override
	public List<OpenF1Driver> drivers(int sessionKey) {
		return fetch("/drivers", OpenF1Driver[].class, bySession(sessionKey));
	}

	@Override
	public List<OpenF1Lap> laps(int sessionKey) {
		return fetch("/laps", OpenF1Lap[].class, bySession(sessionKey));
	}

	@Override
	public List<OpenF1Stint> stints(int sessionKey) {
		return fetch("/stints", OpenF1Stint[].class, bySession(sessionKey));
	}

	@Override
	public List<OpenF1Pit> pits(int sessionKey) {
		return fetch("/pit", OpenF1Pit[].class, bySession(sessionKey));
	}

	@Override
	public List<OpenF1RaceControl> raceControl(int sessionKey) {
		return fetch("/race_control", OpenF1RaceControl[].class, bySession(sessionKey));
	}

	@Override
	public List<OpenF1Weather> weather(int sessionKey) {
		return fetch("/weather", OpenF1Weather[].class, bySession(sessionKey));
	}

	@Override
	public List<OpenF1Position> positions(int sessionKey) {
		return fetch("/position", OpenF1Position[].class, bySession(sessionKey));
	}

	@Override
	public List<OpenF1Interval> intervals(int sessionKey, Instant from, Instant to) {
		return fetch("/intervals", OpenF1Interval[].class, bySessionBetween(sessionKey, from, to));
	}

	@Override
	public List<OpenF1Location> locations(int sessionKey, Instant from, Instant to) {
		return fetch("/location", OpenF1Location[].class, bySessionBetween(sessionKey, from, to));
	}

	@Override
	public List<OpenF1CarData> carData(int sessionKey, Instant from, Instant to) {
		return fetch("/car_data", OpenF1CarData[].class, bySessionBetween(sessionKey, from, to));
	}

	private static String bySession(int sessionKey) {
		return "session_key=" + sessionKey;
	}

	/**
	 * Os filtros de data da OpenF1 usam os operadores no nome do parâmetro ({@code date>=...&date<...}).
	 * O RestClient codifica {@code >} e {@code <} na URL ({@code %3E}, {@code %3C}), e a API aceita.
	 */
	private static String bySessionBetween(int sessionKey, Instant from, Instant to) {
		return bySession(sessionKey) + "&date>=" + from + "&date<" + to;
	}

	private <T> List<T> fetch(String path, Class<T[]> type, String query) {
		String uri = path + "?" + query;
		for (int attempt = 0;; attempt++) {
			RuntimeException failure;
			Duration retryAfter = Duration.ZERO;
			try {
				rateLimiter.acquire();
				T[] body = http.get().uri(uri).retrieve().body(type);
				return body == null ? List.of() : Arrays.asList(body);
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				throw new ImportInterruptedException(e);
			}
			catch (HttpClientErrorException.NotFound e) {
				if (e.getResponseBodyAsString().contains(NO_RESULTS)) {
					return List.of();
				}
				throw new OpenF1Exception("Recurso não encontrado na OpenF1: " + uri, e);
			}
			catch (HttpClientErrorException.TooManyRequests e) {
				failure = e;
				retryAfter = parseRetryAfter(e.getResponseHeaders());
			}
			catch (HttpClientErrorException e) {
				throw new OpenF1Exception("Erro %d na OpenF1: %s".formatted(e.getStatusCode().value(), uri), e);
			}
			catch (HttpServerErrorException | ResourceAccessException e) {
				failure = e;
			}

			if (attempt >= retryPolicy.maxRetries()) {
				throw new OpenF1Exception(
						"OpenF1 falhou após %d tentativas: %s".formatted(attempt + 1, uri), failure);
			}
			Duration backoff = retryPolicy.backoffFor(attempt + 1);
			Duration wait = retryAfter.compareTo(backoff) > 0 ? retryAfter : backoff;
			log.warn("OpenF1 {} falhou ({}); nova tentativa {} de {} em {}", uri, failure.getMessage(), attempt + 1,
					retryPolicy.maxRetries(), wait);
			sleep(wait);
		}
	}

	private void sleep(Duration wait) {
		try {
			sleeper.sleep(wait);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new ImportInterruptedException(e);
		}
	}

	/**
	 * Aceita só a forma em segundos ({@code Retry-After: 30}); a forma com data é ignorada.
	 */
	static Duration parseRetryAfter(HttpHeaders headers) {
		if (headers == null) {
			return Duration.ZERO;
		}
		String value = headers.getFirst(HttpHeaders.RETRY_AFTER);
		if (value == null) {
			return Duration.ZERO;
		}
		try {
			return Duration.ofSeconds(Math.max(0, Long.parseLong(value.trim())));
		}
		catch (NumberFormatException e) {
			return Duration.ZERO;
		}
	}

}
