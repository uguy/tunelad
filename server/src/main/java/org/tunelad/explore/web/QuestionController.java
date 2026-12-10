package org.tunelad.explore.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.tunelad.account.AccountRef;
import org.tunelad.account.CurrentAccount;
import org.tunelad.explore.AskQuestion;
import org.tunelad.explore.AskQuestionCommand;
import org.tunelad.explore.AssistantUnavailableException;
import org.tunelad.explore.CancelQuestion;
import org.tunelad.explore.FollowQuestion;
import org.tunelad.explore.QuestionDTO;
import org.tunelad.explore.QuestionEvent;
import org.tunelad.explore.ReadQuestion;
import org.tunelad.infrastructure.NotFoundException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "tunelad.explore", name = { "enabled", "assistant.enabled" }, havingValue = "true")
@Tag(name = "Explore assistant", description = "Free-form Questions answered by a model with an OpenUI Lang program; "
		+ "present only when explore and its assistant are enabled")
public class QuestionController {

	private static final Duration HEARTBEAT = Duration.ofSeconds(15);

	private final AskQuestion ask;
	private final ReadQuestion read;
	private final CancelQuestion cancel;
	private final FollowQuestion follow;
	private final CurrentAccount currentAccount;

	@PostMapping(value = "api/explore/questions", consumes = MediaType.APPLICATION_JSON_VALUE,
			produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(summary = "Ask the assistant a Question",
			description = "Queues a Question owned by the caller, or answers it at once from the cache of programs when the "
					+ "same Question was answered before. With repairOf (one of the caller's own answered Questions, once) "
					+ "and errors (at most 20 messages of 300 characters), asks for a corrected program after the browser's "
					+ "parser rejected the first. The model is sent only the instructions, the text and, for a repair, the "
					+ "previous program and the errors. Counts against the caller's limit.",
			security = @SecurityRequirement(name = "bearerAuth"))
	@ApiResponse(responseCode = "201", description = "The Question, with its Location",
			headers = @Header(name = "Location", description = "The Question's URL"))
	@ApiResponse(responseCode = "400", description = "A blank text or one over 500 characters, a repair that is not allowed (a second one, or of a Question that is not answered) or oversized errors", content = @Content)
	@ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content)
	@ApiResponse(responseCode = "404", description = "A repair of a Question that is not the caller's, or the assistant is not enabled", content = @Content)
	@ApiResponse(responseCode = "429", description = "The caller asked too often", content = @Content,
			headers = @Header(name = "Retry-After", description = "Seconds to wait", schema = @Schema(type = "integer")))
	@ApiResponse(responseCode = "503", description = "The shared store behind the assistant is unreachable; dashboards and queries are unaffected", content = @Content)
	public Mono<ResponseEntity<QuestionDTO>> ask(@RequestBody AskQuestionCommand command) {
		return account().flatMap(account -> ask.ask(account, command))
				.map(question -> ResponseEntity.created(URI.create("/api/explore/questions/" + question.id()))
						.body(question));
	}

	@GetMapping(value = "api/explore/questions/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(summary = "Read a Question",
			description = "The caller's own Question; its state is queued (with its position), answering, answered (with "
					+ "the complete program), failed or cancelled.",
			security = @SecurityRequirement(name = "bearerAuth"))
	@ApiResponse(responseCode = "200", description = "The Question")
	@ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content)
	@ApiResponse(responseCode = "404", description = "Unknown or expired, someone else's, or the assistant is not enabled", content = @Content)
	@ApiResponse(responseCode = "503", description = "The shared store behind the assistant is unreachable", content = @Content)
	public Mono<QuestionDTO> get(@PathVariable String id) {
		return account().flatMap(account -> read.read(account, id)).switchIfEmpty(Mono.error(NotFoundException::new));
	}

	@DeleteMapping(value = "api/explore/questions/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(summary = "Cancel a Question",
			description = "Stops a queued or running Question: its state becomes cancelled, its stream ends and its model "
					+ "call is dropped. A finished Question is left as it is.",
			security = @SecurityRequirement(name = "bearerAuth"))
	@ApiResponse(responseCode = "200", description = "The Question as it is now")
	@ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content)
	@ApiResponse(responseCode = "404", description = "Unknown or expired, someone else's, or the assistant is not enabled", content = @Content)
	@ApiResponse(responseCode = "503", description = "The shared store behind the assistant is unreachable", content = @Content)
	public Mono<QuestionDTO> cancel(@PathVariable String id) {
		return account().flatMap(account -> cancel.cancel(account, id)).switchIfEmpty(Mono.error(NotFoundException::new));
	}

	@GetMapping(value = "api/explore/questions/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	@Operation(summary = "Follow a Question",
			description = "Server-Sent Events of the caller's own Question, ending after a final one. The stored state "
					+ "comes first. Events: `progress` (data `{position}`, the queue rank, 0 once answering), `text` (data "
					+ "`{text}`, the next piece of the program), and the final `answered` (data `{text}`, the whole "
					+ "program), `failed` (data `{text}`, a message) and `cancelled`. A missed `text` event is made good "
					+ "by `answered`. Comment lines keep idle connections open.",
			security = @SecurityRequirement(name = "bearerAuth"))
	@ApiResponse(responseCode = "200", description = "The event stream",
			content = @Content(mediaType = MediaType.TEXT_EVENT_STREAM_VALUE, schema = @Schema(type = "string")))
	@ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content)
	@ApiResponse(responseCode = "404", description = "Unknown or expired, someone else's, or the assistant is not enabled", content = @Content)
	@ApiResponse(responseCode = "503", description = "The shared store behind the assistant is unreachable", content = @Content)
	public Flux<ServerSentEvent<Map<String, Object>>> events(@PathVariable String id) {
		return account().flatMapMany(account -> follow.follow(account, id))
				.switchIfEmpty(Flux.error(NotFoundException::new))
				.publish(shared -> Flux.merge(shared.map(QuestionController::sse),
						heartbeat().takeUntilOther(shared.then())));
	}

	/** The response only starts, for the browser, with its first line, so an idle queue still needs one now and then. */
	private static Flux<ServerSentEvent<Map<String, Object>>> heartbeat() {
		return Flux.interval(HEARTBEAT).map(tick -> ServerSentEvent.<Map<String, Object>>builder().comment("keepalive").build());
	}

	private static ServerSentEvent<Map<String, Object>> sse(QuestionEvent event) {
		var data = new LinkedHashMap<String, Object>();
		if (event.position() != null) {
			data.put("position", event.position());
		}
		if (event.text() != null) {
			data.put("text", event.text());
		}
		return ServerSentEvent.<Map<String, Object>>builder(data).event(event.type()).build();
	}

	@ExceptionHandler(AssistantUnavailableException.class)
	ResponseEntity<Void> unavailable() {
		return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
	}

	private Mono<AccountRef> account() {
		return currentAccount.get().switchIfEmpty(Mono.error(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED)));
	}
}
