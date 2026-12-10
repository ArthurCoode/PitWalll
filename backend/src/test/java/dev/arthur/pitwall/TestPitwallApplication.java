package dev.arthur.pitwall;

import org.springframework.boot.SpringApplication;

/**
 * Sobe a aplicação localmente com containers do Testcontainers, sem precisar do docker-compose.
 */
public class TestPitwallApplication {

	public static void main(String[] args) {
		SpringApplication.from(PitwallApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
