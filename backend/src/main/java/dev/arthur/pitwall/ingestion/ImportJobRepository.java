package dev.arthur.pitwall.ingestion;

import static dev.arthur.pitwall.ingestion.SqlTime.toInstant;
import static dev.arthur.pitwall.ingestion.SqlTime.toSql;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ImportJobRepository {

	private static final String COLUMNS = "id, session_key, status, endpoint, cursor_ts, error, created_at, updated_at";

	private final JdbcClient jdbc;

	public ImportJobRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/**
	 * Cria um job PENDING. Lança {@link org.springframework.dao.DuplicateKeyException} se a sessão
	 * já tiver um job ativo (índice único parcial {@code uq_import_jobs_active_session}).
	 */
	public ImportJob create(int sessionKey) {
		UUID id = UUID.randomUUID();
		jdbc.sql("INSERT INTO import_jobs (id, session_key, status) VALUES (?, ?, 'PENDING')")
			.params(id, sessionKey)
			.update();
		return findById(id).orElseThrow();
	}

	public Optional<ImportJob> findById(UUID id) {
		return jdbc.sql("SELECT " + COLUMNS + " FROM import_jobs WHERE id = ?")
			.param(id)
			.query(ImportJobRepository::map)
			.optional();
	}

	public Optional<ImportJob> findActive(int sessionKey) {
		return jdbc.sql("SELECT " + COLUMNS + " FROM import_jobs WHERE session_key = ? AND status IN ('PENDING', 'RUNNING')")
			.param(sessionKey)
			.query(ImportJobRepository::map)
			.optional();
	}

	public Optional<ImportJob> findLatest(int sessionKey) {
		return jdbc.sql("SELECT " + COLUMNS + " FROM import_jobs WHERE session_key = ? ORDER BY created_at DESC LIMIT 1")
			.param(sessionKey)
			.query(ImportJobRepository::map)
			.optional();
	}

	/**
	 * Jobs que estavam em andamento quando a aplicação parou.
	 */
	public List<ImportJob> findUnfinished() {
		return jdbc.sql("SELECT " + COLUMNS + " FROM import_jobs WHERE status IN ('PENDING', 'RUNNING') ORDER BY created_at")
			.query(ImportJobRepository::map)
			.list();
	}

	public void markRunning(UUID id) {
		updateStatus(id, ImportStatus.RUNNING, null);
	}

	public void markDone(UUID id) {
		updateStatus(id, ImportStatus.DONE, null);
	}

	public void markFailed(UUID id, String error) {
		updateStatus(id, ImportStatus.FAILED, error);
	}

	/**
	 * Recoloca um job FAILED na fila, preservando etapa e cursor para retomar de onde parou.
	 */
	public void requeue(UUID id) {
		jdbc.sql("UPDATE import_jobs SET status = 'PENDING', error = NULL, updated_at = now() WHERE id = ? AND status = 'FAILED'")
			.param(id)
			.update();
	}

	public void saveProgress(UUID id, ImportStep step, Instant cursor) {
		jdbc.sql("UPDATE import_jobs SET endpoint = ?, cursor_ts = ?, updated_at = now() WHERE id = ?")
			.params(step.name(), toSql(cursor), id)
			.update();
	}

	private void updateStatus(UUID id, ImportStatus status, String error) {
		jdbc.sql("UPDATE import_jobs SET status = ?, error = ?, updated_at = now() WHERE id = ?")
			.params(status.name(), error, id)
			.update();
	}

	private static ImportJob map(ResultSet rs, int row) throws SQLException {
		String step = rs.getString("endpoint");
		return new ImportJob(
				rs.getObject("id", UUID.class),
				rs.getInt("session_key"),
				ImportStatus.valueOf(rs.getString("status")),
				step == null ? null : ImportStep.valueOf(step),
				toInstant(rs, "cursor_ts"),
				rs.getString("error"),
				toInstant(rs, "created_at"),
				toInstant(rs, "updated_at"));
	}

}
