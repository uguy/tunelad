package org.tunelad.playlist;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PlaylistInputTest {

    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
    private static final Validator VALIDATOR = FACTORY.getValidator();

    @AfterAll
    static void closeValidatorFactory() {
        FACTORY.close();
    }

    @Test
    void validates_name_and_description_limits() {
        assertThat(VALIDATOR.validate(new PlaylistInput(null, null))).isNotEmpty();
        assertThat(VALIDATOR.validate(new PlaylistInput(" ", null))).isNotEmpty();
        assertThat(VALIDATOR.validate(new PlaylistInput("x".repeat(80), "x".repeat(500)))).isEmpty();
        assertThat(VALIDATOR.validate(new PlaylistInput("x".repeat(81), null))).isNotEmpty();
        assertThat(VALIDATOR.validate(new PlaylistInput("Playlist", "x".repeat(501)))).isNotEmpty();
    }
}
