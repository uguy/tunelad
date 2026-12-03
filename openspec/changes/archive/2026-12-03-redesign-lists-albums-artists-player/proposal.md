# Proposal

## Why

The track, tune and set lists are dense and noisy: every Track card carries a waveform, tags, comments and a
Performances grid, and the edit forms show key, notes and ABC fields nobody fills in most of the time. Albums can only be
created and read, so tracks cannot be put on one afterwards, and the bulk import cannot say which Artist or Album a
folder belongs to. Artists are only names with a kind, there is nowhere to browse them or complete what is known about
them, and the player offers no way to see the Track it plays. The screens were designed on the canvas
https://claude.ai/artifact/38g7cseegmenpqj42jDdag (13 boards), borrowing the structure of Spotify's list, album and artist
pages while keeping Tune Lad's palette and its Tunes.

## What Changes

- **Lists (Tracks, Tunes, Sets).** Rows replace cards: play button, generated artwork, title and Artist, Album, date
  added, time, Favourite / Playlist / menu actions. A List / Compact switch in the toolbar (remembered per browser):
  List shows two lines per row with Owner, tags, Tunes, Performances and comments behind the row's expander; Compact is
  one 36 px line with a Tunes column. No waveform in rows (the waveform moves to the player and the Track view).
- **Edit a Track** in a side drawer: title, Artist, Album (a picker of existing Albums that can also create one),
  description behind a link, and per Tune only its start offset. Key, notes and ABC sit under a collapsed "Details"
  per Performance, opened when one holds a value.
- **Bulk import** takes an Artist and an Album for the whole batch, overridable per folder group and per file, with the
  folder name offered as a suggestion. Neither field is required: with both empty the import runs as it does today, from the
  files' tags and the folder hint; the files of one folder land on one Album record in file order.
- **Albums.** A cover grid page with filters (All, Complete, Missing audio), an Album page like Spotify's, and an edit
  dialog (title, Artist, release date, description, cover; reorder, remove and add Tracks). New REST calls edit and delete an
  Album, upload its cover and set its Tracks.
- **Selection.** Rows get checkboxes (shift-click selects a range); the toolbar becomes an action bar: Add to album,
  Add to playlist, Set artist (sets the Artist of the selected Tracks).
- **Player.** Previous and Next stay as they are (they already exist). The progress line is replaced by a 28 px
  waveform with tune markers, which seeks. Clicking the Track in the player opens a Track view at `/tracks/{id}` with
  the large waveform, Tunes with play-from-offset, Transcriptions, comments and the queue ("Up next").
- **Artists.** A new Artists page (filters by kind and instrument, sort, profile completeness, a "Needs info" queue),
  an Artist page (albums, tracks most recent first, most played Tunes, members or bands) and an edit dialog. An Artist gains
  origin, active-since year, instruments, bio, website and a photo, and a Band's members gain the years they were
  members. Every one of these details, like the Album's cover, release date and description, is optional and filled by hand
  where no source found it: each records whether it was declared or found, so a later enrichment fills only what is empty.

- **Search the net.** An Album with an Artist and a title, and any Artist, get a "Search the net" button that asks the
  enrichment sources on request: for an Album its track list (added as Catalogue Tracks, no audio), the Tunes of each
  track, release date and cover; for an Artist its kind, members, origin, active-since year, instruments, website and
  photo. Only empty values are filled and each records its source. A Catalogue Track made this way is where the audio of
  the next scan lands, so folder imports need fewer manual steps. MusicBrainz (new, asked first among the external sources, never for Tune details) gives an Artist's kind, origin,
  active-since year, instruments, website, members with years and Wikipedia link, and an Album's release date, track list and
  cover. The track list and the Tunes of each track come from MusicBrainz, thesession.org, irishtune.info, then Wikipedia
  (titles only), the Tunes of a MusicBrainz list from thesession.org or irishtune.info when their track count is the same; irishtune.info also gives the instruments of an Album's musicians and a
  Tune's key (its tune search), and Wikipedia the Artist's photo and short bio. Every Artist and Band gets an automated short bio: an attributed Wikipedia
  extract when one exists, otherwise a sentence or two generated from the known details. The same lookups also run by themselves, in the background, when an Artist, an Album or a Tune is added, and
  again when one is edited and something new can be found; a Tune and a Track get the button too. Enrichment never starts
  itself or a bulk import, remembers what it already tried, and asks the sources one entity at a time. Audio imported from a
  folder takes the place of a matching Catalogue Track, so the placeholders found for an Album do not leave duplicates.

No REST change is breaking: new endpoints and new optional response fields only.

## Capabilities

### New Capabilities
<!-- None: every behaviour belongs to an existing Modulith module's spec. Albums and Artists live in the track module. -->

### Modified Capabilities
- `enrichment`: on-request and automatic (on add and on edit) enrichment of Albums (track list, Tunes per track, release date,
  cover), Artists (kind, members, origin, active-since, instruments, website, photo) and Tunes (author, Reference
  transcription, usual key); a remembered attempt per entity; track lists from MusicBrainz, thesession.org, irishtune.info and Wikipedia;
  instruments from irishtune.info; the new MusicBrainz source and the short bio.
- `track`: list rows and the List / Compact views replace the Track card requirements; Track edit drawer; Track view page;
  selection and action bar; Album editing and Track membership (`PUT`/`DELETE /api/albums/{id}`, `/tracks`); Albums cover
  grid and Album page; Artist profile fields, `GET /api/artists` with filters, and the Artist pages; directory import
  with Artist and Album.
- `media`: the player bar shows a waveform in place of the progress control and opens the Track view; Artist photos are
  served like Album covers.
- `playlist`: adding a selection of Tracks to a Playlist from a list.
- `tune`: the Tunes list uses the shared row layout and views; "Search the net" on the Tune page.
- `set`: the Sets list uses the shared row layout and views.

## Impact

- Modules: `track` (REST, persistence: new Artist columns, album membership), `enrichment` (MusicBrainz source, short bio, four on-request endpoints, listeners that enrich added and edited Albums, Artists and Tunes, a table of attempts, Wikipedia track lists and Artist details), `media` (UI only), `playlist`, `tune`, `set`
  (UI only). Frontend: `app/src/routes/{tracks,tunes,sets,albums,artists}`, `app/src/lib` (player bar, row, selection,
  view-mode state), `app/src/routes/tracks/upload`.
- REST: new `GET /api/artists`, `PUT /api/artists/{id}/profile`, `PUT`/`DELETE /api/artists/{id}/photo`,
  `GET /api/artists/{id}/albums|tracks`, `PUT /api/albums/{id}`, `DELETE /api/albums/{id}`, `PUT`/`DELETE
  /api/albums/{id}/cover`, `POST` and `PUT /api/albums/{id}/tracks`, `PATCH /api/tracks` (Artist of several Tracks), `POST /api/albums/{id}/enrich`, `POST /api/artists/{id}/enrich`, `POST /api/tunes/{id}/enrich` and `POST /api/tracks/{id}/enrich`; an upload part `matchCatalogue`; the
  members call also accepts years; extended `ArtistDTO` and
  `AlbumDTO`. OpenAPI description updated accordingly. One Liquibase changeset adds the Artist, Album and membership columns.
- Live events: `artist.changed` (new); the `album`, `artist` and `tune` events carry the origin of the change (an Account, an upload, enrichment or a bulk import); `album.changed` also fires on membership changes.
- ADRs: new 0011 (MusicBrainz as a source, its terms and politeness) and 0012 (enrichment when entities are added, attempts
  remembered); 0004 amended (Artist photo, a short attributed bio extract). `tunelad.enrichment.musicbrainz.contact` is
  configurable and defaults to the repository URL, as the maintainer approved.
- Glossary: no new term; "Profile" is not introduced, an Artist's details are called its *details*.
- Suggested PR title: `feat(ui): redesign the lists and add albums editing and artists pages`. Because the change is large it
  is split in reviewable task groups (one commit each); it may be shipped as several PRs if preferred.

## Out of scope

- "Add to set" in the selection bar: a Set holds Tunes, not Tracks, so the mockup entry is dropped.
- Cropping or resizing uploaded images (they are validated and stored as sent, within a size limit).
- Changing the playback engine, queue rules, Previous / Next behaviour or the audio formats.
- Server-side saved view preferences (List / Compact is a browser setting).
- Finding an Album's description by enrichment (MusicBrainz annotations are CC BY-NC-SA and are never stored): it stays manual.
- A track's duration (Catalogue Tracks have no audio to measure; MusicBrainz knows it, but it is not stored).
- Spotify or another source as well as MusicBrainz; each would need its own ADR.
- An LLM-written bio.
- Choosing which found tracks to keep before they are added: placeholders are removed like any Catalogue Track.
