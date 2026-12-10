package org.tunelad.set;

/** In how many distinct Sets the second Tune is played right after the first. */
public record TunePairCount(String firstTuneId, String secondTuneId, long sets) {}
