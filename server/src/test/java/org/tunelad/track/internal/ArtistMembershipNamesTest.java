package org.tunelad.track.internal;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ArtistMembershipNamesTest {

    @Test
    void ignores_blank_member_names_and_deduplicates_case_insensitively() {
        assertThat(ArtistMembership.distinctMemberNames(Arrays.asList("A", " ", "a ", "", null, " B ")))
                .containsExactly("A", "B");
    }

    @Test
    void missing_member_names_produce_an_empty_list() {
        assertThat(ArtistMembership.distinctMemberNames(null)).isEqualTo(List.of());
    }
}
