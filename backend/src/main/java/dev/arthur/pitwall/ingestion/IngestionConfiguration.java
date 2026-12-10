package dev.arthur.pitwall.ingestion;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class IngestionConfiguration {

	/**
	 * Uma virtual thread por import. Quase todo o tempo do import é espera (rate limit e rede),
	 * que é exatamente o caso em que virtual threads custam quase nada.
	 * No desligamento, {@code shutdownNow} interrompe os imports, que ficam RUNNING e são retomados depois.
	 */
	@Bean(destroyMethod = "shutdownNow")
	ExecutorService importExecutor() {
		return Executors.newVirtualThreadPerTaskExecutor();
	}

}
