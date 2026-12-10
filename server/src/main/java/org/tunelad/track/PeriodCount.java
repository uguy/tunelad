package org.tunelad.track;

import java.time.LocalDate;

/** How many Tracks with audio were added in the period that starts on this day. */
public record PeriodCount(LocalDate period, long tracks) {}
