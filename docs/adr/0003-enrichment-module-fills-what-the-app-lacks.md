---
status: proposed
---

# An enrichment module fills in what a Track lacks, from sources, in the background

The README promises that dropping a file or a directory discovers the Tunes, the Artist and its members, the Album with its cover and release date, and each Tune's composer and ABC, drawing on every available source (declared data, thesession.org, Wikipedia, Spotify). A new `enrichment` module owns this: it listens to `track` and `identification` events, asks the sources, and answers through commands to `track`, `tune` and `identification`, so no module calls another directly. Whatever is found and is not yet in the app is stored (Artist, Band and its Musicians, Album, Tune), even when incomplete.

Every stored value keeps its Provenance: a found value fills an empty one and never replaces a declared one, and an Account's edit always wins over a later import. When sources disagree, the first to answer wins in a fixed order: declared data, declared Albums, thesession.org, Wikipedia, Spotify; nothing is merged. Enrichment runs only in the background: a source that is down or slow is skipped and the Track is left to review; retrying is manual. Covers are copied into `media` and served by the app, never hotlinked.

## Considered options

- **Put the sources inside `track`**: rejected because `track` would depend on every external API and on `tune` and `identification` internals, and each new source would touch it.
- **Enrich synchronously during upload**: rejected because upload must never wait on a third party.
- **Merge values from several sources**: rejected because the result cannot be explained or corrected; first answer wins is predictable.
- **Hotlink covers**: rejected because links die and viewers' requests leak to the source.

## Consequences

- `track`, `tune` and `identification` expose commands the new module may use; `enrichment` is allowed to depend only on their `command` and `event` named interfaces.
- Albums, Artist kinds and Band members record who set them, so a re-run is safe.
- A Track whose Album or Set could not be found is shown in a derived "to review" filter, not a stored state.
- Spotify's licensing and credentials are settled by its own ADR when that slice starts.
