package org.tunelad.track;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TrackOwnerTest {

    @Test
    void the_owner_acts_as_a_plain_account() {
        var account = new TrackOwner("alice", "Alice Smith").asAccount();

        assertThat(account.id()).isEqualTo("alice");
        assertThat(account.displayName()).isEqualTo("Alice Smith");
        assertThat(account.admin()).isFalse();
    }
}
