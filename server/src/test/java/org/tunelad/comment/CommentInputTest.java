package org.tunelad.comment;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CommentInputTest {

    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
    private static final Validator VALIDATOR = FACTORY.getValidator();

    @AfterAll
    static void closeValidatorFactory() {
        FACTORY.close();
    }

    @Test
    void trims_text_and_validates_the_nonblank_length_boundary() {
        assertThat(new CommentInput("  Lovely flute \n").text()).isEqualTo("Lovely flute");
        assertThat(VALIDATOR.validate(new CommentInput("  "))).isNotEmpty();
        assertThat(VALIDATOR.validate(new CommentInput("x".repeat(2000)))).isEmpty();
        assertThat(VALIDATOR.validate(new CommentInput("x".repeat(2001)))).isNotEmpty();
    }
}
