package dev.arthur.pitwall.shared;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class TimeConfiguration {

	/** Todo código que depende do tempo recebe este Clock; os testes usam um relógio controlado. */
	@Bean
	Clock clock() {
		return Clock.systemUTC();
	}

}
