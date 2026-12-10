package org.tunelad.explore.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.tunelad.account.CurrentAccount;
import org.tunelad.explore.DashboardDTO;
import org.tunelad.explore.DashboardSummary;
import org.tunelad.explore.ExploreService;
import org.tunelad.infrastructure.NotFoundException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "tunelad.explore", name = "enabled", havingValue = "true")
@Tag(name = "Explore", description = "Dashboards over the statistics of the catalogue; present only when explore is enabled")
public class ExploreController {

	private final ExploreService explore;
	private final CurrentAccount currentAccount;

	@GetMapping(value = "api/explore/dashboards", produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(summary = "List the dashboards",
			description = "The dashboards in a stable order. Answers 404 when explore is not enabled.",
			security = @SecurityRequirement(name = "bearerAuth"))
	@ApiResponse(responseCode = "200", description = "The dashboards")
	@ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content)
	@ApiResponse(responseCode = "404", description = "Explore is not enabled", content = @Content)
	public Flux<DashboardSummary> list() {
		return account().thenMany(explore.dashboards());
	}

	@GetMapping(value = "api/explore/dashboards/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(summary = "Read a dashboard",
			description = "The layout of the dashboard, a tree of components, with the figures it shows already in it; "
					+ "ranked lists have at most 50 rows and rows for a tune or an artist carry the UI path to link to.",
			security = @SecurityRequirement(name = "bearerAuth"))
	@ApiResponse(responseCode = "200", description = "The dashboard")
	@ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content)
	@ApiResponse(responseCode = "404", description = "No such dashboard, or explore is not enabled", content = @Content)
	public Mono<DashboardDTO> get(@PathVariable String id) {
		return account().flatMap(account -> explore.dashboard(account, id))
				.switchIfEmpty(Mono.error(NotFoundException::new));
	}

	@GetMapping(value = "api/explore/queries/{name}", produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(summary = "Run a statistics query",
			description = "The arguments of the query are the query parameters, each a bounded integer or one of a fixed "
					+ "set of words; the same queries feed the dashboards. Answers one object per row, keyed by column "
					+ "name, with at most 50 rows; an href key holds the UI path of the tune or artist a row stands for. "
					+ "Limited per account: over the limit answers 429 with Retry-After in seconds.",
			security = @SecurityRequirement(name = "bearerAuth"))
	@ApiResponse(responseCode = "200", description = "The rows",
			content = @Content(array = @ArraySchema(schema = @Schema(type = "object",
					example = "{\"Tune\": \"The Kesh\", \"Sets\": 12, \"href\": \"/tunes/abc\"}"))))
	@ApiResponse(responseCode = "400", description = "An unknown parameter, or a value that is not an integer in range or one of the choices", content = @Content)
	@ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content)
	@ApiResponse(responseCode = "404", description = "No such query, or explore is not enabled", content = @Content)
	@ApiResponse(responseCode = "429", description = "The account queried too often", content = @Content,
			headers = @Header(name = "Retry-After", description = "Seconds to wait", schema = @Schema(type = "integer")))
	public Mono<List<Map<String, Object>>> query(@PathVariable String name,
			@RequestParam Map<String, String> parameters) {
		return account().flatMap(account -> explore.query(account, name, parameters));
	}

	private Mono<org.tunelad.account.AccountRef> account() {
		return currentAccount.get().switchIfEmpty(Mono.error(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED)));
	}
}
