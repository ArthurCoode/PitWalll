package dev.arthur.pitwall.ingestion;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * Conversão entre {@link Instant} e TIMESTAMPTZ. O driver do PostgreSQL não aceita {@code Instant}
 * diretamente, mas aceita {@link OffsetDateTime}. Usar UTC evita depender do fuso da JVM.
 */
final class SqlTime {

	private SqlTime() {
	}

	static OffsetDateTime toSql(Instant instant) {
		return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
	}

	static Instant toInstant(ResultSet rs, String column) throws SQLException {
		OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
		return value == null ? null : value.toInstant();
	}

}
