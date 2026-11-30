Issue: #868

# Proposal

## Why

The README promises the Artist, and the band members if it is a Band. Enrichment already classifies an Artist and stores Band members when a source finds them (`ClassifyArtist`, `EnrichmentSource.findArtist`), but the only source today, thesession.org, answers empty for Artists, so nothing is ever found. Wikipedia (#870) and Spotify (#872) are separate slices. ADR 0003 puts declared data first in the order: this slice adds that first source, so a Band an Account already declared is recognised under its other spellings and its members are reused instead of looked up again.

## What Changes

- New enrichment source `declared-bands`, first in the default order (`tunelad.enrichment.sources`, default `declared-bands,thesession`). For an unclassified Artist or a Band without members, it finds a declared Band of the same name once case, whitespace, punctuation and a leading "The" are ignored (e.g. a Track credited "Bothy Band" when "The Bothy Band" is a declared Band) and answers with its kind and its members.
- Found values are stored with `declared-bands` as their Provenance source and rank above every external source; a kind or members an Account set are never changed.
- `track` exposes a read query for declared Bands matching a name, through its public API, so `enrichment` never reaches into `track` internals.
- The pipeline asks for an Artist's kind and members only while the Artist is unclassified or a Band without members.
- The Artist and Band responses and OpenAPI description already carry `kind`, `kindSource` and `members`; they document `declared-bands` as a source id.

Modules: `enrichment`, `track`. REST API: description only (documented source id), no breaking change. UI: none.

## Capabilities

### New Capabilities

### Modified Capabilities
- `enrichment`: a declared-Bands source answers first for an Artist's kind and members; the pipeline stops asking once an Artist is classified with members.
- `track`: a declared Band can be looked up by normalised name through the public API.

## Impact

- `server/.../enrichment/internal` (new source, pipeline guard, properties default), `server/.../track` (`TrackService` query, `ArtistDTO` docs, internal repository).
- Possibly `package-info.java` allowed dependencies of `enrichment` (already allows `track`).
- `GLOSSARY.md`: Source mentions declared Bands among the first sources; `README.adoc` features if user-visible.

## Out of scope

- Wikipedia and Spotify sources (#870, #872), the review queue (#869).
- Merging members from several sources, or editing members in the UI (an Account can already classify Artists and edit Band members).
- Fuzzy name matching beyond case, whitespace, punctuation and a leading "The".
- Retrying automatically; re-runs stay manual.

Suggested PR title: `feat(enrichment): discover bands and their members from sources`
