package dev.arthur.pitwall.api;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import dev.arthur.pitwall.ingestion.SessionNotFoundException;
import dev.arthur.pitwall.ingestion.openf1.OpenF1Exception;
import dev.arthur.pitwall.replay.InvalidSpeedException;
import dev.arthur.pitwall.replay.RoomExceptions;

/**
 * Converte exceções em respostas no formato Problem Details (RFC 9457). Estender
 * {@link ResponseEntityExceptionHandler} faz os erros do próprio Spring (validação, JSON inválido)
 * saírem no mesmo formato.
 */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

	@ExceptionHandler({ ResourceNotFoundException.class, SessionNotFoundException.class, RoomExceptions.RoomNotFound.class })
	ProblemDetail notFound(RuntimeException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
	}

	@ExceptionHandler(AdminAccessException.InvalidToken.class)
	ProblemDetail unauthorized(AdminAccessException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, e.getMessage());
	}

	@ExceptionHandler(AdminAccessException.Disabled.class)
	ProblemDetail disabled(AdminAccessException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
	}

	/**
	 * A OpenF1 falhou ao buscar os metadados da sessão (o resto do import roda em segundo plano).
	 */
	@ExceptionHandler(OpenF1Exception.class)
	ProblemDetail upstream(OpenF1Exception e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, "Falha ao consultar a OpenF1");
	}

	@ExceptionHandler({ RoomExceptions.InvalidCommand.class, InvalidSpeedException.class })
	ProblemDetail badRequest(RuntimeException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
	}

	@ExceptionHandler(RoomExceptions.SessionNotAvailable.class)
	ProblemDetail conflict(RuntimeException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
	}

	@ExceptionHandler(RoomExceptions.TooManyRooms.class)
	ProblemDetail tooManyRooms(RuntimeException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, e.getMessage());
	}

}
