/**
 * Explore: read-only Dashboards over the statistics that Tunes, Sets and Tracks publish, each a layout of components
 * together with the figures it shows.
 */
@org.springframework.modulith.ApplicationModule(
		allowedDependencies = { "infrastructure", "account", "tune", "set", "track" }
)
@org.springframework.lang.NonNullApi
package org.tunelad.explore;
