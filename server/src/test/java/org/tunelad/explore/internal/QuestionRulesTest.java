package org.tunelad.explore.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.explore.AskQuestionCommand;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.infrastructure.NotFoundException;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QuestionRulesTest {

	private static AskQuestionCommand ask(String text) {
		return new AskQuestionCommand(text, null, null);
	}

	private static AskQuestionCommand repair(List<String> errors) {
		return new AskQuestionCommand("Top tunes?", "q1", errors);
	}

	private static Question answered(String owner) {
		return Question.queued("q1", owner, "Top tunes?", Instant.EPOCH, null).answered("root = Text(\"x\")");
	}

	@Test
	void the_text_is_trimmed() {
		assertThat(QuestionRules.validate(ask("  Top tunes?  ")).text()).isEqualTo("Top tunes?");
	}

	@Test
	void a_blank_or_missing_text_is_refused() {
		for (var text : new String[] { null, "", "   \n" }) {
			assertThatThrownBy(() -> QuestionRules.validate(ask(text))).isInstanceOf(BadRequestException.class);
		}
	}

	@Test
	void five_hundred_characters_pass_and_five_hundred_and_one_do_not() {
		assertThat(QuestionRules.validate(ask("a".repeat(500))).text()).hasSize(500);
		assertThatThrownBy(() -> QuestionRules.validate(ask("a".repeat(501)))).isInstanceOf(BadRequestException.class);
	}

	@Test
	void errors_only_go_with_a_repair() {
		assertThatThrownBy(() -> QuestionRules.validate(new AskQuestionCommand("Top?", null, List.of("e"))))
				.isInstanceOf(BadRequestException.class);
	}

	@Test
	void a_repair_takes_twenty_errors_of_three_hundred_characters() {
		var errors = Collections.nCopies(20, "e".repeat(300));

		var asked = QuestionRules.validate(repair(errors));

		assertThat(asked.isRepair()).isTrue();
		assertThat(asked.errors()).hasSize(20);
	}

	@Test
	void more_errors_or_a_longer_one_are_refused() {
		var tooMany = IntStream.range(0, 21).mapToObj(i -> "e").toList();

		assertThatThrownBy(() -> QuestionRules.validate(repair(tooMany))).isInstanceOf(BadRequestException.class);
		assertThatThrownBy(() -> QuestionRules.validate(repair(List.of("e".repeat(301)))))
				.isInstanceOf(BadRequestException.class);
	}

	@Test
	void an_answered_question_of_the_account_can_be_repaired() {
		QuestionRules.checkRepairable(answered("a1"), "a1");
	}

	@Test
	void someone_elses_question_is_not_found() {
		assertThatThrownBy(() -> QuestionRules.checkRepairable(answered("a1"), "a2")).isInstanceOf(NotFoundException.class);
	}

	@Test
	void a_second_repair_a_repair_of_a_repair_or_an_unanswered_question_is_refused() {
		var twice = answered("a1").markRepaired();
		var aRepair = Question.repair("q2", "a1", "Top?", Instant.EPOCH, "q1", List.of()).answered("p");
		var queued = Question.queued("q3", "a1", "Top?", Instant.EPOCH, null);

		for (var question : List.of(twice, aRepair, queued)) {
			assertThatThrownBy(() -> QuestionRules.checkRepairable(question, "a1")).isInstanceOf(BadRequestException.class);
		}
	}
}
