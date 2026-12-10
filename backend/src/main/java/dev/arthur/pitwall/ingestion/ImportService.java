package dev.arthur.pitwall.ingestion;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import dev.arthur.pitwall.ingestion.openf1.OpenF1Api;
import dev.arthur.pitwall.ingestion.openf1.OpenF1Session;

/**
 * Ponto de entrada dos imports: decide se cria, reaproveita ou retoma um job, e o executa em
 * segundo plano numa virtual thread.
 */
@Service
public class ImportService {

	private static final Logger log = LoggerFactory.getLogger(ImportService.class);

	private final OpenF1Api api;

	private final IngestionRepository data;

	private final ImportJobRepository jobs;

	private final SessionImporter importer;

	private final ExecutorService executor;

	public ImportService(OpenF1Api api, IngestionRepository data, ImportJobRepository jobs, SessionImporter importer,
			@Qualifier("importExecutor") ExecutorService executor) {
		this.api = api;
		this.data = data;
		this.jobs = jobs;
		this.importer = importer;
		this.executor = executor;
	}

	/**
	 * Regras:
	 * <ul>
	 * <li>já existe job ativo para a sessão: devolve esse job, sem criar outro;</li>
	 * <li>o último job falhou: recoloca na fila, retomando de onde parou;</li>
	 * <li>senão: busca a sessão na OpenF1, grava e cria um job novo. Reimportar uma sessão já
	 * importada é permitido e não duplica dados.</li>
	 * </ul>
	 */
	public ImportJob start(int sessionKey) {
		Optional<ImportJob> active = jobs.findActive(sessionKey);
		if (active.isPresent()) {
			return active.get();
		}

		Optional<ImportJob> latest = jobs.findLatest(sessionKey);
		if (latest.isPresent() && latest.get().status() == ImportStatus.FAILED) {
			jobs.requeue(latest.get().id());
			return submit(jobs.findById(latest.get().id()).orElseThrow());
		}

		OpenF1Session session = api.session(sessionKey).orElseThrow(() -> new SessionNotFoundException(sessionKey));
		data.upsertSession(session);
		try {
			return submit(jobs.create(sessionKey));
		}
		catch (DuplicateKeyException e) {
			// Outra requisição criou o job entre a verificação e o INSERT; o índice único garantiu um só.
			return jobs.findActive(sessionKey).orElseThrow(() -> e);
		}
	}

	public Optional<ImportJob> find(UUID id) {
		return jobs.findById(id);
	}

	/**
	 * Retoma jobs que estavam PENDING ou RUNNING quando a aplicação parou (queda ou desligamento).
	 * Vale para uma instância só da aplicação, que é o cenário da v1.
	 */
	@EventListener(ApplicationReadyEvent.class)
	public void resumeUnfinished() {
		for (ImportJob job : jobs.findUnfinished()) {
			log.info("Retomando import {} da sessão {} (etapa {}, cursor {})", job.id(), job.sessionKey(), job.step(),
					job.cursor());
			submit(job);
		}
	}

	private ImportJob submit(ImportJob job) {
		executor.submit(() -> importer.run(job));
		return job;
	}

}
