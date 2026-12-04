package org.tunelad.track.internal;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** The text fields of a Track an Account declared: what the audio's tags say never replaces them. Immutable. */
public final class Provenance {

    private static final Provenance NONE = new Provenance(EnumSet.noneOf(TextField.class));

    private final Set<TextField> declared;

    private Provenance(Set<TextField> declared) {
        this.declared = declared;
    }

    public static Provenance none() {
        return NONE;
    }

    public static Provenance all() {
        return new Provenance(EnumSet.allOf(TextField.class));
    }

    public boolean isDeclared(TextField field) {
        return declared.contains(field);
    }

    public Provenance declare(TextField... fields) {
        var next = EnumSet.copyOf(declared);
        next.addAll(Arrays.asList(fields));
        return new Provenance(next);
    }

    /** The stored names, in field order. */
    public List<String> toColumn() {
        return declared.stream().map(TextField::column).toList();
    }

    /** A name this code does not know (an old row) is ignored rather than failing the load. */
    public static Provenance fromColumn(List<String> names) {
        var fields = EnumSet.noneOf(TextField.class);
        for (var field : TextField.values()) {
            if (names.contains(field.column())) {
                fields.add(field);
            }
        }
        return new Provenance(fields);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Provenance that && declared.equals(that.declared);
    }

    @Override
    public int hashCode() {
        return declared.hashCode();
    }

    @Override
    public String toString() {
        return "Provenance" + declared;
    }
}
