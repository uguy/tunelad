/**
 * Explore: read-only Dashboards over the statistics that Tunes, Sets and Tracks publish, each an OpenUI Lang program whose
 * figures the browser fetches from the queries.
 */
@org.springframework.modulith.ApplicationModule(
		allowedDependencies = { "infrastructure", "account", "tune", "set", "track" }
)
@org.springframework.lang.NonNullApi
package org.tunelad.explore;
