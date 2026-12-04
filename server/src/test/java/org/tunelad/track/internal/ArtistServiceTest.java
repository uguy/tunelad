package org.tunelad.track.internal;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ArtistServiceTest {

    @Test
    void ignores_blank_member_names_and_deduplicates_case_insensitively() {
        assertThat(DefaultArtistService.distinctMemberNames(Arrays.asList("A", " ", "a ", "", null, " B ")))
                .containsExactly("A", "B");
    }

    @Test
    void missing_member_names_produce_an_empty_list() {
        assertThat(DefaultArtistService.distinctMemberNames(null)).isEqualTo(List.of());
    }
}
