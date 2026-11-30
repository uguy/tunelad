package org.tunelad.enrichment.internal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

import java.time.Duration;
import java.util.List;

/**
 * @param sources the ids of the sources to ask, in order: the first to answer for a value wins
 * @param timeout how long one source may take to answer one lookup before it is skipped
 * @param cover   the limits of a cover download
 */
@ConfigurationProperties("tunelad.enrichment")
public record EnrichmentProperties(@DefaultValue({"declared-bands", "thesession", "irishtune", "wikipedia"}) List<String> sources,
                                   @DefaultValue("10s") Duration timeout,
                                   @DefaultValue Cover cover) {

    /**
     * @param maxSize      the largest image copied
     * @param timeout      how long the whole download may take
     * @param allowPrivate whether a cover may be fetched from a private, loopback or link-local address; only for tests
     */
    public record Cover(@DefaultValue("5MB") DataSize maxSize,
                        @DefaultValue("10s") Duration timeout,
                        @DefaultValue("false") boolean allowPrivate) {
    }
}
