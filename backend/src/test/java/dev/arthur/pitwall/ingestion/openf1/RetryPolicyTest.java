package dev.arthur.pitwall.ingestion.openf1;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;

class RetryPolicyTest {

	private final RetryPolicy policy = new RetryPolicy(10, Duration.ofSeconds(2), Duration.ofSeconds(60));

	@Test
	void doublesTheWaitOnEachRetry() {
		assertThat(policy.backoffFor(1)).isEqualTo(Duration.ofSeconds(2));
		assertThat(policy.backoffFor(2)).isEqualTo(Duration.ofSeconds(4));
		assertThat(policy.backoffFor(3)).isEqualTo(Duration.ofSeconds(8));
	}

	@Test
	void capsTheWaitAtMaxBackoff() {
		assertThat(policy.backoffFor(6)).isEqualTo(Duration.ofSeconds(60));
		assertThat(policy.backoffFor(1_000)).isEqualTo(Duration.ofSeconds(60));
	}

}
