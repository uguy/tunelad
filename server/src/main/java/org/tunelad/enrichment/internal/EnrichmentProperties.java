package org.tunelad.enrichment.internal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;
import java.util.List;

/**
 * @param sources the ids of the sources to ask, in order: the first to answer for a value wins
 * @param timeout how long one source may take to answer one lookup before it is skipped
 */
@ConfigurationProperties("tunelad.enrichment")
public record EnrichmentProperties(@DefaultValue("thesession") List<String> sources,
                                   @DefaultValue("10s") Duration timeout) {
}
