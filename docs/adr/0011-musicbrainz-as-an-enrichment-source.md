---
status: accepted
---

# MusicBrainz is an enrichment source for Artists, Albums and track lists, asked first of the external sources

MusicBrainz is the best structured source for an Artist (type, area, life span, band members with dates and instruments, official website, links) and for an Album (release group, first release date, release track list, the Cover Art Archive front cover). It has no ABC, author or key for a Tune, so it is never asked for those. The order of ADR 0003 therefore becomes declared data, declared Albums, MusicBrainz, thesession.org, irishtune.info, then Wikipedia. Without this the first source asked would be the one with the least structure, and MusicBrainz's data would rarely be reached.

It is read through its JSON web service (`/ws/2`, `fmt=json`): an artist search with an exact name match, then one lookup with relationships; a release-group search by Artist and title, then a lookup of its earliest release with recordings; the cover from `coverartarchive.org/release-group/<mbid>/front`, copied per ADR 0003 and never hotlinked. A search whose top result is not the only exact match, or whose score is under the threshold, counts as not known, since many Irish Artists share names; so does a page that is not about that Artist or Album, and an unreachable, slow or failing MusicBrainz is skipped like any Source.

## Terms of use

- The data used (names, dates, kinds, relationships, titles, positions) is core data, released under CC0. Annotations and other text are CC BY-NC-SA, are sparse, and are never stored: an Album's description is not filled from MusicBrainz. The Provenance `musicbrainz` records where a value came from.
- MusicBrainz asks commercial users for a plan. Tune Lad is a non-commercial pet project; whoever runs it commercially must review this ADR first.

## Politeness

- Every request carries a User-Agent made of the application name, its version and a contact, as MusicBrainz requires, so it can reach whoever runs the application instead of blocking it.
- One request at a time and at least one second between two, across the whole application: a single shared gate delays them, so the background lookups and an Account's request cannot overlap.
- No retries: a 503 (throttled) counts as unreachable for that lookup, and a later request tries again.
- The contact is `tunelad.enrichment.musicbrainz.contact`, by default the project's public repository URL. The maintainer approved that URL explicitly, for MusicBrainz only; it names the repository owner's handle and nothing else personal is sent. Anyone running their own instance should replace it with their own contact. No other source receives a contact.

## Considered options

- **Leave MusicBrainz last in the order**: rejected, its structured answers would rarely be reached because the earlier sources answer first, even with less.
- **The MusicBrainz data dumps**: rejected, a database to host, load and keep current for what costs one or two lookups per entity.
- **Store annotations as descriptions**: rejected, the licence is non-commercial share-alike and the text is sparse.

## Consequences

- An Album enrichment that needs several MusicBrainz requests takes several seconds; the request on demand answers within `tunelad.enrichment.on-request-timeout`, counting a slow MusicBrainz as unreachable.
- MusicBrainz knowing an Artist or Album makes it win over thesession.org, irishtune.info and Wikipedia for what it gives, so a mistake there shows with the Provenance `musicbrainz` until an Account declares the value.
- Dropping `musicbrainz` from `tunelad.enrichment.sources` removes the source.
