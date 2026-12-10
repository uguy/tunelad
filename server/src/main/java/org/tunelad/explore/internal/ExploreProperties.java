package org.tunelad.explore.internal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param enabled whether the Explore resources exist at all: off, {@code /api/explore/**} answers 404
 */
@ConfigurationProperties("tunelad.explore")
public record ExploreProperties(@DefaultValue("false") boolean enabled) {
}
