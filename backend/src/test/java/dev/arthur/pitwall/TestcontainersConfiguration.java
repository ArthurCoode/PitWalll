package dev.arthur.pitwall;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Sobe TimescaleDB e Redis reais em Docker para os testes de integração.
 * As imagens são as mesmas do docker-compose.yml: mantenha as duas em sincronia.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

	static final DockerImageName TIMESCALE_IMAGE =
			DockerImageName.parse("timescale/timescaledb:2.32.3-pg18").asCompatibleSubstituteFor("postgres");

	static final DockerImageName REDIS_IMAGE = DockerImageName.parse("redis:8.12-alpine");

	@Bean
	@ServiceConnection
	PostgreSQLContainer postgresContainer() {
		return new PostgreSQLContainer(TIMESCALE_IMAGE);
	}

	@Bean
	@ServiceConnection(name = "redis")
	GenericContainer<?> redisContainer() {
		return new GenericContainer<>(REDIS_IMAGE).withExposedPorts(6379);
	}

}
