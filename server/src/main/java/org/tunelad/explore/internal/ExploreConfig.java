package org.tunelad.explore.internal;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.tunelad.infrastructure.RateLimits;
import org.tunelad.set.SetStatistics;
import org.tunelad.track.TrackStatistics;
import org.tunelad.tune.TuneCatalog;
import org.tunelad.tune.TuneStatistics;


/** The queries and their registry; like every bean of Explore, only there when {@code tunelad.explore.enabled} is true. */
@Configuration
@ConditionalOnProperty(prefix = "tunelad.explore", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(ExploreProperties.class)
class ExploreConfig {

	@Bean
	QueryRegistry queryRegistry(TuneStatistics tunes, SetStatistics sets, TrackStatistics tracks, TuneCatalog catalog) {
		return new QueryRegistry(Queries.all(tunes, sets, tracks, catalog));
	}

	@Bean
	QueryLimiter queryLimiter(RateLimits limits, ExploreProperties properties) {
		return new QueryLimiter(limits, properties.queryRateLimit().policy(), java.time.Clock.systemUTC());
	}
}
