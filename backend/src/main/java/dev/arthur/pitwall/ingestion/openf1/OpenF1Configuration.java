package dev.arthur.pitwall.ingestion.openf1;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import dev.arthur.pitwall.shared.Sleeper;

@Configuration(proxyBeanMethods = false)
class OpenF1Configuration {

	@Bean
	RateLimiter openF1RateLimiter(OpenF1Properties properties) {
		return SlidingWindowRateLimiter.system(List.of(
				new SlidingWindowRateLimiter.Limit(properties.requestsPerSecond(), Duration.ofSeconds(1)),
				new SlidingWindowRateLimiter.Limit(properties.requestsPerMinute(), Duration.ofMinutes(1))));
	}

	@Bean
	OpenF1Client openF1Client(RestClient.Builder builder, OpenF1Properties properties, RateLimiter openF1RateLimiter) {
		return new OpenF1Client(restClient(builder, properties), openF1RateLimiter,
				new RetryPolicy(properties.maxRetries(), properties.initialBackoff(), properties.maxBackoff()),
				Sleeper.SYSTEM);
	}

	/**
	 * Também usado pelos testes, para que eles exercitem a mesma configuração HTTP da produção.
	 */
	static RestClient restClient(RestClient.Builder builder, OpenF1Properties properties) {
		HttpClient httpClient = HttpClient.newBuilder().connectTimeout(properties.connectTimeout()).build();
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
		requestFactory.setReadTimeout(properties.readTimeout());
		return builder.baseUrl(properties.baseUrl()).requestFactory(requestFactory).build();
	}

}
