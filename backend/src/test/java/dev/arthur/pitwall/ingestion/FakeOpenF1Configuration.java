package dev.arthur.pitwall.ingestion;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration(proxyBeanMethods = false)
public class FakeOpenF1Configuration {

	/** {@code @Primary}: substitui o cliente HTTP real em todos os testes de integração. */
	@Bean
	@Primary
	FakeOpenF1Api fakeOpenF1Api() {
		return new FakeOpenF1Api();
	}

}
