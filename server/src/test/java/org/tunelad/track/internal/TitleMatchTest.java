package org.tunelad.track.internal;

import org.junit.jupiter.api.Test;

import java.util.HashSet;

import static org.assertj.core.api.Assertions.assertThat;

class TitleMatchTest {

    @Test
    void aNumberlessMatchDropsALeadingTrackNumber() {
        assertThat(TitleMatch.isNumberlessMatch("01 Five and Drive", "Five and Drive")).isTrue();
        assertThat(TitleMatch.isNumberlessMatch("Five and Drive", "2. Five and Drive")).isTrue();
        assertThat(TitleMatch.isNumberlessMatch("03 - Five and Drive", "FIVE, AND DRIVE")).isTrue();
        assertThat(TitleMatch.isNumberlessMatch("Five and Drive", "Six and Drive")).isFalse();
    }

    @Test
    void anExactMatchIgnoresCaseAndPunctuationButKeepsTheNumber() {
        assertThat(TitleMatch.isExactMatch("Five and Drive!", "five and drive")).isTrue();
        assertThat(TitleMatch.isExactMatch("Five, Drive", "five drive")).isTrue();
        assertThat(TitleMatch.isExactMatch("01 Five Drive", "Five Drive")).isFalse();
        assertThat(TitleMatch.isExactMatch("01 Five Drive", "01. FIVE DRIVE")).isTrue();
    }

    @Test
    void aBlankTitleNeverMatches() {
        assertThat(TitleMatch.isExactMatch("", "")).isFalse();
        assertThat(TitleMatch.isExactMatch(null, null)).isFalse();
        assertThat(TitleMatch.isNumberlessMatch("  ", "!!")).isFalse();
        assertThat(TitleMatch.isBlank("...")).isTrue();
        assertThat(TitleMatch.isNumberlessBlank(null)).isTrue();
        assertThat(TitleMatch.isNumberlessBlank("01 Five")).isFalse();
    }

    @Test
    void anExistingTitleIsKnownInEitherForm() {
        var known = new HashSet<String>();
        TitleMatch.rememberExisting(known, "01 Five and Drive");

        assertThat(TitleMatch.isKnownIn(known, "Five and Drive")).isTrue();
        assertThat(TitleMatch.isKnownIn(known, "01 five, and drive")).isTrue();
        assertThat(TitleMatch.isKnownIn(known, "Six and Drive")).isFalse();
        assertThat(TitleMatch.isKnownIn(known, "")).isFalse();
    }

    @Test
    void anAddedTitleIsKnownInTheExactFormOnly() {
        var known = new HashSet<String>();
        TitleMatch.rememberAdded(known, "01 Five and Drive");

        assertThat(TitleMatch.isKnownIn(known, "01 Five and Drive")).isTrue();
        assertThat(TitleMatch.isKnownIn(known, "Five and Drive")).isFalse();
    }
}
