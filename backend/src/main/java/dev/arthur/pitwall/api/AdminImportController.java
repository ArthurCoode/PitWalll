package dev.arthur.pitwall.api;

import java.time.Instant;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import dev.arthur.pitwall.ingestion.ImportJob;
import dev.arthur.pitwall.ingestion.ImportService;
import dev.arthur.pitwall.ingestion.ImportStatus;
import dev.arthur.pitwall.ingestion.ImportStep;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

@RestController
@RequestMapping("/api/admin/imports")
class AdminImportController {

	record ImportRequest(@NotNull @Positive Integer sessionKey) {
	}

	record ImportJobResponse(UUID id, int sessionKey, ImportStatus status, ImportStep step, Instant cursor,
			String error, Instant createdAt, Instant updatedAt) {

		static ImportJobResponse from(ImportJob job) {
			return new ImportJobResponse(job.id(), job.sessionKey(), job.status(), job.step(), job.cursor(),
					job.error(), job.createdAt(), job.updatedAt());
		}

	}

	private final ImportService imports;

	AdminImportController(ImportService imports) {
		this.imports = imports;
	}

	/**
	 * 202 Accepted: o import roda em segundo plano. Acompanhe pelo GET com o id devolvido.
	 */
	@PostMapping
	@ResponseStatus(HttpStatus.ACCEPTED)
	ImportJobResponse start(@Valid @RequestBody ImportRequest request) {
		return ImportJobResponse.from(imports.start(request.sessionKey()));
	}

	@GetMapping("/{id}")
	ImportJobResponse get(@PathVariable UUID id) {
		return imports.find(id).map(ImportJobResponse::from).orElseThrow(() -> new ResourceNotFoundException("Import " + id + " não encontrado"));
	}

}
