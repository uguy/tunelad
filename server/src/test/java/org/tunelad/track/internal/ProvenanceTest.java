package org.tunelad.track.internal;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ProvenanceTest {

    @Test
    void declaresAFieldWithoutChangingTheOriginal() {
        var none = Provenance.none();
        var declared = none.declare(TextField.ARTIST);

        assertThat(declared.isDeclared(TextField.ARTIST)).isTrue();
        assertThat(declared.isDeclared(TextField.TITLE)).isFalse();
        assertThat(none.isDeclared(TextField.ARTIST)).isFalse();
    }

    @Test
    void allDeclaresEveryField() {
        for (var field : TextField.values()) {
            assertThat(Provenance.all().isDeclared(field)).isTrue();
            assertThat(Provenance.none().isDeclared(field)).isFalse();
        }
    }

    @Test
    void roundTripsThroughTheStoredNames() {
        var provenance = Provenance.none().declare(TextField.TITLE, TextField.ALBUM);

        assertThat(provenance.toColumn()).containsExactly("title", "album");
        assertThat(Provenance.fromColumn(provenance.toColumn())).isEqualTo(provenance);
        assertThat(Provenance.fromColumn(Provenance.all().toColumn())).isEqualTo(Provenance.all());
    }

    @Test
    void ignoresAnUnknownStoredName() {
        assertThat(Provenance.fromColumn(List.of("title", "mood")))
                .isEqualTo(Provenance.none().declare(TextField.TITLE));
    }
}
