package dev.arthur.pitwall.api;

import java.time.Instant;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Consultas de leitura para a tela de seleção e para o painel. */
@Repository
class SessionCatalog {

	record SessionSummary(int sessionKey, int meetingKey, int year, String circuit, String sessionType,
			Instant dateStart, boolean imported, Integer totalLaps) {
	}

	record DriverInfo(int driverNumber, String acronym, String fullName, String teamName, String teamColour) {
	}

	private final JdbcClient jdbc;

	SessionCatalog(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	List<SessionSummary> sessions() {
		return jdbc.sql("""
				SELECT s.session_key, s.meeting_key, s.year, s.circuit, s.session_type, s.date_start,
				       s.imported_at IS NOT NULL AS imported,
				       (SELECT max(l.lap_number) FROM laps l WHERE l.session_key = s.session_key) AS total_laps
				FROM sessions s
				ORDER BY s.date_start DESC
				""")
			.query((rs, i) -> new SessionSummary(rs.getInt("session_key"), rs.getInt("meeting_key"),
					rs.getInt("year"), rs.getString("circuit"), rs.getString("session_type"),
					rs.getTimestamp("date_start").toInstant(), rs.getBoolean("imported"),
					rs.getObject("total_laps", Integer.class)))
			.list();
	}

	boolean exists(int sessionKey) {
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM sessions WHERE session_key = ?)")
			.param(sessionKey)
			.query(Boolean.class)
			.single();
	}

	List<DriverInfo> drivers(int sessionKey) {
		return jdbc.sql("""
				SELECT driver_number, name_acronym, full_name, team_name, team_colour
				FROM drivers WHERE session_key = ? ORDER BY driver_number
				""")
			.param(sessionKey)
			.query((rs, i) -> new DriverInfo(rs.getInt("driver_number"), rs.getString("name_acronym"),
					rs.getString("full_name"), rs.getString("team_name"), rs.getString("team_colour")))
			.list();
	}

}
