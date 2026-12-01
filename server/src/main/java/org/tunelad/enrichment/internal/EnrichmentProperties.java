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
 * @param musicbrainz the settings of the MusicBrainz source
 * @param onRequestTimeout how long a request to enrich an Album, an Artist or a Tune may take in all: the sources still
 *                         running then count as unreachable
 * @param automatic        whether Albums, Artists and Tunes that an Account or an upload adds or edits are searched for in the background
 * @param retryAfter       how old the last attempt for an entity must be for an edit to search again when it still has empty details
 */
@ConfigurationProperties("tunelad.enrichment")
public record EnrichmentProperties(@DefaultValue({"declared-bands", "musicbrainz", "thesession", "irishtune", "wikipedia"}) List<String> sources,
                                   @DefaultValue("10s") Duration timeout,
                                   @DefaultValue Cover cover,
                                   @DefaultValue MusicBrainz musicbrainz,
                                   @DefaultValue("30s") Duration onRequestTimeout,
                                   @DefaultValue("true") boolean automatic,
                                   @DefaultValue("7d") Duration retryAfter) {

    /**
     * @param contact where MusicBrainz can reach whoever runs this application, sent in the User-Agent of every request:
     *                by default the project's public repository, which is approved for this use only
     */
    public record MusicBrainz(@DefaultValue("https://github.com/uguy/tunelad") String contact) {
    }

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
