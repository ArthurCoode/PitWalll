package dev.arthur.pitwall.ingestion;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import dev.arthur.pitwall.ingestion.IngestionRepository.SessionRange;
import dev.arthur.pitwall.ingestion.openf1.OpenF1Api;

/**
 * Executa um job de import, etapa por etapa, salvando o progresso para poder retomar.
 *
 * <p>Como retomar: o job guarda a etapa atual e, nas etapas com janela, o início da próxima janela.
 * Ao retomar, as etapas anteriores são puladas e a etapa atual recomeça do cursor. Se o processo
 * cair no meio de uma janela, essa janela é importada de novo, o que é seguro porque toda
 * inserção é idempotente.
 */
@Component
public class SessionImporter {

	private static final Logger log = LoggerFactory.getLogger(SessionImporter.class);

	private final OpenF1Api api;

	private final IngestionRepository data;

	private final ImportJobRepository jobs;

	private final IngestionProperties properties;

	public SessionImporter(OpenF1Api api, IngestionRepository data, ImportJobRepository jobs,
			IngestionProperties properties) {
		this.api = api;
		this.data = data;
		this.jobs = jobs;
		this.properties = properties;
	}

	public void run(ImportJob job) {
		int sessionKey = job.sessionKey();
		MDC.put("sessionKey", String.valueOf(sessionKey));
		MDC.put("importJobId", job.id().toString());
		try {
			SessionRange session = data.findSessionRange(sessionKey)
				.orElseThrow(() -> new IllegalStateException("Sessão " + sessionKey + " não está no banco"));
			Instant rangeStart = session.start().minus(properties.marginBeforeStart());
			Instant rangeEnd = session.end().plus(properties.marginAfterEnd());

			jobs.markRunning(job.id());
			log.info("Import iniciado (etapa inicial: {}, cursor: {})", job.step(), job.cursor());

			for (ImportStep step : stepsFrom(job.step())) {
				boolean resuming = step == job.step();
				if (step.windowed()) {
					Instant from = resuming && job.cursor() != null ? job.cursor() : rangeStart;
					importWindowed(job, step, from, rangeEnd);
				}
				else {
					jobs.saveProgress(job.id(), step, null);
					importLight(sessionKey, step);
				}
			}

			data.markSessionImported(sessionKey);
			jobs.markDone(job.id());
			log.info("Import concluído");
		}
		catch (ImportInterruptedException e) {
			log.warn("Import interrompido; o job continua RUNNING e será retomado na próxima inicialização");
		}
		catch (RuntimeException e) {
			log.error("Import falhou", e);
			jobs.markFailed(job.id(), describe(e));
		}
		finally {
			MDC.remove("sessionKey");
			MDC.remove("importJobId");
		}
	}

	private static List<ImportStep> stepsFrom(ImportStep resumeStep) {
		List<ImportStep> all = Arrays.asList(ImportStep.values());
		return resumeStep == null ? all : all.subList(resumeStep.ordinal(), all.size());
	}

	private void importLight(int sessionKey, ImportStep step) {
		switch (step) {
			case DRIVERS -> data.insertDrivers(api.drivers(sessionKey));
			case LAPS -> data.insertLaps(api.laps(sessionKey));
			case STINTS -> data.insertStints(api.stints(sessionKey));
			case PIT -> data.insertPitStops(api.pits(sessionKey));
			case RACE_CONTROL -> data.insertRaceControl(api.raceControl(sessionKey));
			case WEATHER -> data.insertWeather(api.weather(sessionKey));
			case POSITION -> data.insertPositions(api.positions(sessionKey));
			default -> throw new IllegalArgumentException(step + " usa janelas de tempo");
		}
		log.info("Etapa {} concluída", step);
	}

	private void importWindowed(ImportJob job, ImportStep step, Instant from, Instant to) {
		int sessionKey = job.sessionKey();
		jobs.saveProgress(job.id(), step, from);
		List<TimeWindow> windows = TimeWindow.split(from, to, properties.windowSize());
		for (int i = 0; i < windows.size(); i++) {
			TimeWindow w = windows.get(i);
			int rows = switch (step) {
				case INTERVALS -> insert(api.intervals(sessionKey, w.start(), w.end()), data::insertIntervals);
				case LOCATION -> insert(api.locations(sessionKey, w.start(), w.end()), data::insertLocations);
				case CAR_DATA -> insert(api.carData(sessionKey, w.start(), w.end()), data::insertCarData);
				default -> throw new IllegalArgumentException(step + " não usa janelas de tempo");
			};
			jobs.saveProgress(job.id(), step, w.end());
			log.info("Etapa {}: janela {}/{} ({} registros)", step, i + 1, windows.size(), rows);
		}
	}

	private static <T> int insert(List<T> rows, Consumer<List<T>> writer) {
		writer.accept(rows);
		return rows.size();
	}

	private static String describe(Throwable e) {
		String message = e.getClass().getSimpleName() + ": " + e.getMessage();
		return message.length() > 1000 ? message.substring(0, 1000) : message;
	}

}
