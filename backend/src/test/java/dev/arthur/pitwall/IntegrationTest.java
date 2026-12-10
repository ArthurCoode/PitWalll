package dev.arthur.pitwall;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import dev.arthur.pitwall.ingestion.FakeOpenF1Configuration;

/**
 * Configuração única dos testes de integração. Todas as classes usam exatamente a mesma, então o
 * Spring reaproveita um só contexto (e um só par de containers) para todas.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = "pitwall.admin.token=" + IntegrationTest.ADMIN_TOKEN)
@Import({ TestcontainersConfiguration.class, FakeOpenF1Configuration.class })
public @interface IntegrationTest {

	String ADMIN_TOKEN = "test-admin-token";

}
