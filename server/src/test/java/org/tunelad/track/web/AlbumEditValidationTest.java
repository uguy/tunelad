package org.tunelad.track.web;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AlbumEditValidationTest {

    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
    private static final Validator VALIDATOR = FACTORY.getValidator();

    @AfterAll
    static void closeValidatorFactory() {
        FACTORY.close();
    }

    @Test
    void validates_required_fields_and_length_boundaries() {
        assertThat(VALIDATOR.validate(new AlbumEdit(" ", "Dervish", null, null))).isNotEmpty();
        assertThat(VALIDATOR.validate(new AlbumEdit("At the End of the Day", null, null, null))).isNotEmpty();
        assertThat(VALIDATOR.validate(new AlbumEdit("x".repeat(200), "x".repeat(200), "x".repeat(2000), null)))
                .isEmpty();
        assertThat(VALIDATOR.validate(new AlbumEdit("x".repeat(201), "Dervish", null, null))).isNotEmpty();
        assertThat(VALIDATOR.validate(new AlbumEdit("Title", "Dervish", "x".repeat(2001), null))).isNotEmpty();
    }
}
