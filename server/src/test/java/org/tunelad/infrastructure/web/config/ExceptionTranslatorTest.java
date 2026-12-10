package org.tunelad.infrastructure.web.config;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.tunelad.account.AccountRef;
import org.tunelad.account.CurrentAccount;
import org.tunelad.explore.ExploreService;
import org.tunelad.explore.web.ExploreController;
import org.tunelad.infrastructure.TooManyRequestsException;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The 429 reaches the response with its header; standalone, so no Spring context starts. */
class ExceptionTranslatorTest {

	private final ExploreService explore = mock(ExploreService.class);
	private final CurrentAccount currentAccount = mock(CurrentAccount.class);
	private final WebTestClient client = WebTestClient
			.bindToController(new ExploreController(explore, currentAccount))
			.controllerAdvice(new ExceptionTranslator()).build();

	private void refuseWith(Duration retryAfter) {
		when(currentAccount.get()).thenReturn(Mono.just(new AccountRef("a", "Alice", false)));
		when(explore.query(any(), any(), any())).thenReturn(Mono.error(new TooManyRequestsException(retryAfter)));
	}

	@Test
	void a_refused_query_answers_429_with_retry_after_rounded_up_to_whole_seconds() {
		refuseWith(Duration.ofMillis(1200));

		client.get().uri("/api/explore/queries/dance_types").exchange()
				.expectStatus().isEqualTo(429).expectHeader().valueEquals("Retry-After", "2");
	}

	@Test
	void retry_after_is_at_least_one_second() {
		refuseWith(Duration.ofMillis(5));

		client.get().uri("/api/explore/queries/dance_types").exchange()
				.expectStatus().isEqualTo(429).expectHeader().valueEquals("Retry-After", "1");
	}
}
