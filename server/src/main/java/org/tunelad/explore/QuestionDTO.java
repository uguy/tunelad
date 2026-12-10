package org.tunelad.explore;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

/** A Question as the Account sees it. */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "A Question to the assistant")
public record QuestionDTO(String id, String text,
		@Schema(description = "queued, answering, answered, failed or cancelled") String state,
		@Schema(description = "The complete OpenUI Lang program, once answered") String program,
		@Schema(description = "While queued, the rank among the Questions waiting, 1 being next") Long position,
		@Schema(description = "When failed, what happened") String message) {
}
