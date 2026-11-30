/**
 * Enrichment: after a Track is saved or changed, asks sources, in a configured order, for what it lacks (an Album's
 * release date and cover, an Artist's kind and Band members) and stores what they find through the commands of
 * {@code track} (a found cover is copied into {@code media} first), in the background. The first source that answers for a value wins; values are never merged, a failing
 * or slow source is skipped, and nothing is retried automatically.
 */
@org.springframework.modulith.ApplicationModule(
		allowedDependencies = { "infrastructure", "track", "track::event", "track::command", "media" }
)
@org.springframework.lang.NonNullApi
package org.tunelad.enrichment;
