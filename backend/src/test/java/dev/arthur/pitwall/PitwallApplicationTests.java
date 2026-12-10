package dev.arthur.pitwall;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class PitwallApplicationTests {

	@Autowired
	JdbcClient jdbc;

	@Test
	void contextLoads() {
	}

	@Test
	void migrationCreatesTimeSeriesTablesAsHypertables() {
		List<String> hypertables = jdbc
				.sql("SELECT hypertable_name FROM timescaledb_information.hypertables ORDER BY hypertable_name")
				.query(String.class)
				.list();

		assertThat(hypertables).containsExactly(
				"car_data", "car_location", "intervals", "positions", "race_control", "weather");
	}

}
