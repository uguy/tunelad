# Design

## Context

See proposal.md for the motivation. The screens are in `mockups/` (images in `png/`, standalone `html/`, the canvas source and an index in `mockups/README.md` that maps each
screen to its requirements and tasks); they are a visual reference, not code to port.

Current state that shapes the approach:

- Albums and Artists belong to the `track` module (`track/internal/{Album,Artist}*`, `track/web/{AlbumController,ArtistController}`).
  Albums can be created and read; Artists have a kind and members (`PUT /api/artists/{id}`, `/members`). A Track points to its
  Album by `albumId`/`albumPosition`; an Album is unique by Artist and title, and a Track's `artist` and `album` text already
  resolve to those records on upload and edit.
- The player already has Previous and Next (`PlayerBar.svelte`, `player.svelte.ts`, spec `media`), a queue taken from the list
  a Track was started from, and a Track list whose rows fetch their waveform and their detail lazily when visible.
- `TrackList.svelte` (680 lines) is one card per Track and holds playback, waveform, comments, editing and details; the Tunes
  and Sets pages have their own markup. `AbcViewer.svelte` owns an abcjs synth that plays a transcription.
- Only `Menu` exists as an overlay; there is no dialog or drawer. Frontend rules: theme tokens only, `refreshOnLive`,
  Playwright tests mock the API with `page.route`.

## Goals / Non-Goals

**Goals:**
- One row component and one view-mode state shared by the Tracks, Tunes and Sets lists, so the three stay alike.
- Fewer requests than today: no waveform fetch per row (only the loaded Track has one), and the existing lazy detail fetch
  only when the Tunes are shown.
- Album and Artist editing on the shared records, without a new module or event style.

**Non-Goals:**
- A new playback engine, a server-side queue, or per-user preferences stored on the server.
- Resizing, cropping or format conversion of images; see proposal "Out of scope".

## Decisions

### Backend

**D1. Everything stays in the `track` module.** Artist details and Album arrangement extend the existing controllers and
services. No new module, so no new `allowedDependencies`. *Alternative:* an `artist` module: rejected, Artists are already
referenced by `ClassifyArtist` and Performances, and splitting would force an event or named interface between tracks and
artists for no benefit.

**D2. Artist details are columns, instruments a child table.** One Liquibase changeset in `track.sql` adds nullable
`origin`, `active_since`, `bio`, `website` and `detail_sources` (jsonb, field to source) to `track_artists`, `description`
and a matching source to `track_albums`, `member_from` and `member_until` (years) to `track_band_members`, and creates
`track_artist_instruments(artist_id, name)` with a unique index on `(artist_id, lower(name))`, so the instrument filter and uniqueness are plain SQL. *Alternatives:* a `text[]` column
(awkward with R2DBC codecs and filtering) or `jsonb` (no uniqueness); both rejected. The API's `PUT /profile` replaces all
details at once (an absent field clears it), which keeps the dialog's Save a single call and avoids partial-update rules. It
is separate from `PUT /api/artists/{id}` (kind) and `/members` because those have their own conflict rules (409).

**D3. Counts and completeness are computed in the list query.** `trackCount`, `albumCount`, `tuneCount` are aggregates joined
in `GET /api/artists` and `GET /api/artists/{id}`; `completeness` is the number of set fields among kind, instruments, origin,
`activeSince`, bio over five, so `needsInfo` is `completeness < 0.5` in SQL. Paging is keyset-based like `AlbumCursor`; the
cursor for `sort=tracks|albums|tunes` is the (count, id) pair of the last row, so a page never repeats or skips an Artist.
At Tune Lad's scale (hundreds of Artists) the aggregates are cheap; if they stop being so, a materialised view is the next
step, not a cache in the application.

**D4. Album membership is one transactional operation.** `POST /api/albums/{id}/tracks` and `PUT /api/albums/{id}/tracks` run
in a `TransactionalOperator`: authorisation first (the existing "Owner or administrator may change a Track" check for every
Track that joins or leaves; reordering Tracks already on the Album is open to any authenticated Account because the Album is a
shared record like an Artist), then positions are rewritten to be contiguous from 1, the vacated Album is compacted, and
`AlbumChanged` is published once per affected Album after commit. Removing a Catalogue Track from an Album deletes it (it has
no audio and no other home); `DELETE /api/albums/{id}` follows the same rule. The request is all or nothing: one forbidden
Track is a 403 for all (spec scenario "A Track of someone else"). *Alternative:* per-Track `PUT /api/tracks/{id}` calls from
the browser: rejected, not atomic and N round trips for a selection.

**D5. A new `ArtistChanged` event, like `AlbumChanged`.** Published after `PUT /profile`, kind and members changes. The `live`
module already forwards track events by name; `artist.changed` is added to its mapping the same way `album.changed` is, so
Artist pages and lists use `refreshOnLive`. The artist's `topTunes` is a query over Performances joined to Tunes (top 10 by
number of distinct Tracks).

**D6. Track list payload unchanged.** The Compact *Tunes* column needs Performances, which the list does not return today.
The rows keep fetching `GET /api/tracks/{id}` when they come into view (as they already do for the Tune preview), and only in
Compact or when expanded; List fetches on expand. *Alternative:* add a `tunes` summary to list items (and the search index):
a bigger, additive REST change that is the right move if Compact proves slow, tracked as an open question.

**D7. OpenAPI.** Every new endpoint gets `@Operation`/`@ApiResponse` as the existing controllers do; `ArtistDTO` gains the
details, `photoUrl`, `detailSources`, counts, `completeness` and `topTunes`, and its members and bands carry their years;
`AlbumDTO` gains `description` and `detailSources`, and list-level `trackCount` and
`playableTrackCount` (for the grid badge, computed in the list query). A new `ArtistPage` mirrors `AlbumPage`.

**D2b. Provenance for every detail.** Most of these fields will be typed by hand because enrichment will not find them, so each
value records `declared` or the finding source, as `kindSource` and `coverSource` already do. `detailSources` maps a field to its
source in the DTOs; an Account's write sets `declared`; commands from enrichment (existing pattern: `ClassifyArtist`,
`FillAlbum`) fill only empty values or ones from a lower-priority source. No source is extended here (proposal, Out of scope),
but the rule is in place so that one can be added later without overwriting manual work.

**D2c. Images reuse the media `CoverStore`.** An Album cover is already stored whole by `CoverStore` and served by
`GET /api/albums/{id}/cover`; an Artist photo uses the same store under the key `artist/<id>` (the store gives keys no meaning
and Album ids never contain `/`) and is served by `GET /api/artists/{id}/photo` from the same controller. Upload is a `PUT` of
the image as the body, handled in the `track` web layer (Album and Artist owners), which calls `CoverStore` (the `track` module
already may depend on `media`) and records the declared source and `coverUrl`/`photoUrl`. Validation: the first bytes decide
the type (JPEG, PNG, WebP), never the declared content type; at most 2 MB, read with a bounded `DataBuffer` join so a larger
body is cut off (413) without being held; served with `X-Content-Type-Options: nosniff`. No decoding or resizing, so no image
library and no blocking work. *Alternatives:* a separate image table or object storage: rejected, covers are small and the
store exists. A `multipart` upload: rejected, a single binary body is simpler and what the browser sends from a `File`.

**D2d. Batch Artist edit.** `PATCH /api/tracks` takes the ids and one Artist name and applies it in one transaction with the
same rights rule as D4. *Alternative:* N `PUT /api/tracks/{id}` calls: rejected, not atomic and it would resend each Track's
Performances.

### Enrichment on request

**D14. Two on-request services next to the background pipeline (also used by the automatic runs, D19 to D21).** `EnrichmentPipeline` works from a Track; the new
`AlbumEnrichment` and `ArtistEnrichment` services work from an Album or an Artist and reuse the same ordered
`EnrichmentSource`s, the same fill-only-empty commands (`FillAlbum`, `ClassifyArtist`, `AddCatalogueTrack`) and the same
`outranks` rule, so the order and provenance cannot drift between the two paths. Their controllers live in the `enrichment`
module (`POST /api/albums/{id}/enrich`, `/api/artists/{id}/enrich`); the URL space of `albums` and `artists` is shared by
path only, and `enrichment` already may use `track` and `track::command`, so no `allowedDependencies` change. Reading the
Album's current Tracks goes through `TrackService`, as the pipeline already does.

**D15. The source contract grows, and the sources already know more than they say.** `EnrichmentSource.findTrackList(artist,
album)` returns a `Flux<TrackFinding(position, title?, tunes)>` (default empty). MusicBrainz answers it with real track titles
and positions (D23); thesession.org from the recordings it already reads (`ThesessionRecording.tracks`: the tune ids of each
track, so the title is derived from the Tunes' names); irishtune.info from the track table of the album page
`IrishtuneAlbumPage` already parses (label and Tunes per track), found through its album search; Wikipedia from the
`{{Track listing}}` template of the Album article wikitext it already fetches (titles only). The first source with a list wins
in the configured order (MusicBrainz, thesession, irishtune, Wikipedia). When that list has no Tunes, the Tunes come from the
first of thesession and irishtune whose own list has the same number of tracks, matched by position: a different count means
no Tunes rather than a misaligned guess. `findTunes` stays for a Catalogue Track already on the Album. irishtune.info also
keeps the instruments printed beside each musician on the album page (the parser drops them today) and its tune search (the
home page's second search, next to the album search) finds a hand-made Tune's usual key by name and Dance type. `ArtistFinding`
gains `origin`, `activeSince`, `instruments`, `website`, `photo` (a URI the app copies, like a cover), member years and a
Wikipedia article title. Strict parsing as in ADRs 0004 and 0005: an unrecognised layout or a non-single match counts as
unknown, never as a guess.

**D16. Applying a found track list.** For each found track: skip when its normalised title (case, punctuation, whitespace)
equals one on the Album or its position is taken; otherwise `AddCatalogueTrack` at that position. Then for each Catalogue
Track without Performances, ask `findTunes` per place and store Performances (resolved by title and Dance type through the
existing `TuneCatalog`, else unresolved). Tracks with audio are never touched: Identification owns them. Positions are
unique per Album in the database, so two concurrent requests (the in-flight guard is per replica, in memory) end with the
same Album, not duplicates; that makes the guard best-effort and the operation idempotent, which the 409 relies on only for
the common single-instance case. The `album.changed` event is published once after the run, so open pages refresh.

**D17. Synchronous request with a deadline.** Searching is one chain per source (a search, then at most an album page and a
tune page per source), already bounded by the configured source timeout; the endpoint answers when the chain ends, with a
total deadline (`tunelad.enrichment.on-request-timeout`, default 30 s) after which the sources still running count as
`unreachable`. Everything stays on the reactive chain, with no blocking call (the pipeline's `block()` on the listener thread
is not copied). *Alternative:* 202 plus polling or an event: rejected for now, the wait is short, the UI shows a busy state,
and the summary is the answer.

**D18. Artist details found are filled, never overwritten.** Enriching an Artist sets origin, active-since, instruments,
website, member years, photo and bio only when empty or found by a lower-priority source, marks them with the source in
`detailSources` (D2b), and copies the photo into `CoverStore` (D2c) after the same checks as an upload. The photo comes from the
Wikipedia infobox (or the Commons image MusicBrainz links) and follows the cover rule (copied, shown only beside its Artist, a
risk accepted for a non-commercial pet project). An Album description is not fetched (MusicBrainz annotations are CC BY-NC-SA
and sparse, and are not stored, D23). ADR 0004 is amended for the photo and for the bio extract (D24).

**D19. Enrichment follows the change events, and the events say where a change came from.** `AlbumChanged`, `ArtistChanged`
(also sent when an Artist is created) and `TuneChanged` carry an `origin`: `ACCOUNT`, `UPLOAD`, `ENRICHMENT` (what a source
found, stored through the `track` and `tune` commands) or `IMPORT` (the dumps, bulk imports and a Tune read whole from
thesession.org). `enrichment` reacts to `ACCOUNT` and `UPLOAD` only, so it can listen to events it also causes without
looping and a bulk import never turns into thousands of searches. The listeners are `@SlowModuleListener`s that only queue the
entity, so the change that caused them never waits for or fails with a lookup. `tunelad.enrichment.automatic=false` switches
them off; "Search the net" is unaffected. See ADR 0012.

**D20. Attempts are remembered and claimed before a search starts.** `enrichment_attempts(kind, entity_id, input_hash,
attempted_at)` keeps the last automatic search of each entity and what it was searched by. One `INSERT ... ON CONFLICT DO
UPDATE ... WHERE` claims a search when the entity was never searched, its input changed, or it is still incomplete and the last
attempt is older than `tunelad.enrichment.retry-after` (default 7 days); two claims for the same entity and input let exactly
one win, on one instance or several. A failed lookup is not retried before `retry-after`. The claim is made when the entity's
turn comes, not when it is queued, so a dropped entity is not marked as searched.

**D21. One lookup at a time, on a bounded queue.** The listeners queue the entity (re-read when its turn comes) on a lane of
100 (`Sinks.many().unicast()` over a bounded queue, emptied by `concatMap` with a prefetch of one); an entity already waiting is
not queued twice, and beyond the bound a new one is dropped with a warning, which fails nothing. The lane and the MusicBrainz
gate (D23) keep the sources politely treated. Background runs use the same services as the on-request ones, as a `system`
account for the Sets and Tunes they create.

**D22. Uploaded audio takes the place of a matching Catalogue Track.** The upload gets an optional `matchCatalogue` part. With
it, and an Artist and Album that identify an existing Album, exactly one Catalogue Track without audio whose title matches after
normalising (case, punctuation, whitespace and a leading track number dropped) receives the audio through `AttachAudio` in the
upload's transaction, and the response is 201 with that Track. No match, several matches, a missing Artist or Album or a Session
recording make the file its own Track. Adding Catalogue Tracks compares titles the same way, so a placeholder found after the
file does not duplicate it. Directory imports send `matchCatalogue` for every file (task 11.3).

**D25. The Track page leads to the Set, and creates nothing.** A Track already has the Set it records (every Performance
resolved, see the track spec) and a Set exists on its own, so the page links to it ("Open set"), disables the link with a reason
when a Performance is unresolved, and offers per Tune a link to the Sets page filtered on that Tune (`GET /api/sets?tuneId=`
exists). The critique asked for "Make a set from this track" and "Add tune to a set"; there is no call to edit an Account's Set
and a Track's Set is derived, so both would need new Set behaviour and are left out (a follow-up if wanted).

**D26. Accessibility is a requirement, not a polish pass.** The new screens use the existing rule of `app.css` (white on `accent`
only for icons and large text, filled text controls on `accent-strong`, which `palette.test.ts` already checks), 44 px targets
(36 px in Compact rows, where the row itself is the target), named icon buttons, and a waveform that is a slider with a spoken
value and jumps between Tunes (D8's markers give the jump points). The mockups were drawn with white on `accent`; they are
corrected rather than the tokens. Keyboard reorder in the Album editor already exists as move up and down buttons.

**D23. MusicBrainz is a source, asked first of the external ones, never for Tune details.** It is the best structured source for
an Artist (type, area, life-span, band members with dates and instruments, links) and for an Album (release group, first
release date, release track list, Cover Art Archive front cover); it has no ABC, author or key for Tunes, so it is never asked
for those. The order becomes declared data, declared Albums, MusicBrainz, thesession, irishtune, Wikipedia (the spec's "Sources
answer in a fixed order" is modified). It is read through its JSON web service (`/ws/2`, `fmt=json`): an artist search with an
exact name match, then one lookup with `inc=url-rels+artist-rels` (and `+aliases` to match spellings); a release-group search
by Artist and title, then a lookup of its earliest release with `inc=recordings`; the cover from
`coverartarchive.org/release-group/<mbid>/front` through the existing `CoverFetcher`. A search whose top result is not the only
exact match, or whose score is under the threshold, is unknown (many Irish artists share names). Politeness follows MusicBrainz's
rules: a User-Agent of the application name, version and a contact, one request at a time, at least one second between any two
(a shared `Mono.delay`-based gate for the whole application, so the one-lane queue of D21 and manual requests cannot overlap),
no retries, and a 503 counts as unreachable. The contact is `tunelad.enrichment.musicbrainz.contact`, defaulting to the project's
public repository URL, which the maintainer approved explicitly for this use (the repository owner's handle is in that URL;
nothing else personal is sent). Only public data is read; annotations (CC BY-NC-SA) are never stored, the data used is CC0 and
Tune Lad is non-commercial (MusicBrainz asks commercial users for a plan). ADR 0011 records all of this. *Alternatives:* leaving
the ordering as it was with MusicBrainz last (its structured data would rarely be reached), and the MusicBrainz data dumps (a
database to host for a lookup per entity).

**D24. The short bio.** The Wikipedia extract comes from the article MusicBrainz links (or, failing that, a Wikipedia search with
the existing strict matching) through the MediaWiki `extracts` property, plain text, `exintro`, cut at the last sentence end
within 400 characters, stored with `bioUrl` and the source `wikipedia`; the UI shows "From Wikipedia (CC BY-SA)" with the link,
which is the attribution the licence asks for. When no extract is found, a generator builds one or two English sentences from
the known details with a fixed template per kind (a plain function of the Artist's details, no model call, easy to test),
stored with the source `generated` and rewritten when a detail it states changes (its inputs are hashed with the attempt,
D19). Priority is declared, then `wikipedia`, then `generated`, as `outranks` already expresses. ADR 0004 is amended: a short
extract with attribution is allowed for an Artist's bio, nothing else of Wikipedia prose is copied. *Alternatives:* an extract
only (many Artists would have no bio); an LLM-written bio (an outside dependency, a cost, and text nobody checked).

### Frontend

**D8. A `TrackRow` replaces the card.** `TrackList.svelte` is split: `TrackRow.svelte` (row, expander, actions),
`TrackEditDrawer.svelte`, and the list shell that owns the queue and the selection. Playback glue (`player.playFrom`, offsets)
is reused unchanged. Comments and sheet music move into the expander and load on open.

**D9. View mode and selection are small shared stores.** `viewMode.svelte.ts` (`'list' | 'compact'`, `localStorage`, forced to
List under 640px by a media query read, not by clearing the stored value) is used by the three lists; `selection.svelte.ts`
holds the selected Track ids with range support and clears on query change and Escape. Both are unit-tested with vitest.

**D10. `Dialog.svelte` and `Drawer.svelte` over the native `<dialog>`.** `showModal()` gives focus trapping, Escape and the
backdrop for free, which fits "idiomatic over shortcuts" and the accessibility rule. The drawer is the same element styled
to the edge. Tokens only. Used by the Track drawer, the Album dialog, the Artist dialog and the album picker (a popover on the
action bar, not a dialog).

**D11. The waveform moves to the player and the Track page.** `Waveform.svelte` gets a `compact` variant (28px) and a
`markers` prop (offsets as fractions of the duration); the player bar passes the loaded Track's peaks and markers, fetching the
waveform for the loaded Track only and refreshing it on `waveform.computed`, as rows do today. Drag/keyboard seek reuse the
existing `onseek`. Title, artwork and Artist in the bar become links; the bar stays outside the route tree so playback
continues across pages. The Track page (`/tracks/[id]`, with a `+page.ts` load) reads the Track, its waveform and the
player's queue.

**D12. Tune and Set rows play ABC through one shared synth.** The abcjs synth now inside `AbcViewer.svelte` is extracted to
`abcPlayer.svelte.ts` (one instance, `play(abc[])`, `stop()`), used by `AbcViewer`, the Tunes rows and the Sets rows. Starting
it pauses the audio `player`; starting the audio player stops it. A Set plays its Tunes' Reference transcriptions in order.
*Alternative:* render ABC to audio on the server: rejected, blocking CPU work and a new pipeline for no user gain.

**D13. Import: a resolution function, not three forms.** `importQueue.svelte.ts` gets `artist`/`album` on the batch, on each
folder group and on each item, and a pure `resolve(item)` (item, else group, else batch, else the folder hint) which the
sender uses; all of them are optional and empty by default, so the form has no required field and an import with nothing
filled sends what it sends today; the form shows inherited values as dashed placeholders. The server already accepts `artist`, `album` and
`albumHint` on upload, so no API change; files of one folder resolving to the same Artist and Album already share an Album
record ("An Album is unique by Artist and title").

## Risks / Trade-offs

- **Size.** Thirteen screens in one change is a lot of review. → Task groups are single commits and independent enough to be
  split into several PRs at the maintainer's choice; backend groups (2 to 4) come first and ship nothing visible.
- **Compact fetches many details.** → Lazy fetch on visibility, results cached for the page's life; D6 names the fallback.
- **Rewriting `TrackList`** risks regressions in playback, live refresh and e2e tests. → Keep its tested behaviours (queue,
  waveform events, audio state, identification refresh) in the new components and port the existing vitest and Playwright
  tests rather than rewrite them; `TrackListAudio`/`TrackListSparse` tests move with the code.
- **ABC playback from a list.** Browsers start audio only inside a user gesture and abcjs loads lazily. → The context is made
  in the click, as `AbcViewer` does today; the row button shows a busy state while the synth loads.
- **Moving another Account's Track is refused as a whole.** A mixed selection fails entirely. → The message names the first
  forbidden Track so the user can deselect it.
- **MusicBrainz throttles or blocks.** → The shared one-second gate, no retries, a 503 is "unreachable", and a contact in the
  User-Agent as they ask; the source can be dropped with `tunelad.enrichment.sources`.
- **A generated bio reads wrong or flat.** → Fixed templates over known details only, never invented facts, marked
  "Generated from the details" and replaced by anything better.
- **A source changes its layout.** Parsers go silent, not wrong. → Strict parsing, an unrecognised layout is "unknown", the
  UI says nothing was found, and fixture-based tests pin each layout.
- **Automatic runs surprise people.** An edit or an upload now sends requests to third parties. → Only identifying input or a
  week-old gap triggers a run (D19), bulk imports and enrichment's own changes never do (D20), one lookup at a time (D21), the
  same generic User-Agent and no retries; `tunelad.enrichment.automatic=false` switches the listeners off.
- **Wrong match.** A search by Artist and title can find another Album. → Existing rules: ambiguous or non-matching pages
  count as unknown; added Tracks are placeholders, deletable one by one or by removing them from the Album.
- **Images from a browser.** A user can send any bytes. → Type from magic bytes, size cap, `nosniff`, served from the API
  origin, never inlined as HTML; no server-side decoding.
- **Spotify-like structure, own identity.** Only the structure is borrowed; colours, type and wording stay Tune Lad's.

## Migration Plan

One additive Liquibase changeset (nullable columns, a new table); no data migration, no downtime, rollback by deploying the
previous version (the columns are ignored). The REST changes are additive. Existing links (`/tracks?play=…`, `/albums/{id}`)
keep working.

## Open Questions

- Whether the list DTO should carry a Tunes summary (D6) once Compact is measured on a large collection.
- Whether `retry-after` should differ per entity (a Tune changes less than an Artist's page); one value for all until it hurts.
- Whether the Artists link goes in the main navigation between Albums and Sets or after Albums (the mockup puts it last).
