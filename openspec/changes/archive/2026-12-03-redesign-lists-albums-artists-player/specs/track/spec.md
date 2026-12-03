# Spec Delta

## ADDED Requirements

### Requirement: Tracks carry their date added and duration
Every Track the API returns SHALL include `createdAt` (when it was stored) and `durationSeconds` (its audio length, absent for a Catalogue Track and until the waveform has been built). An Album SHALL include `durationSeconds`, the sum of its Tracks' durations, absent when none is known.

#### Scenario: Date added
- **WHEN** a client reads a Track
- **THEN** it has `createdAt`

#### Scenario: Duration of audio
- **GIVEN** a Track whose audio is 252 seconds long and whose waveform is built
- **THEN** its `durationSeconds` is 252

#### Scenario: No duration yet
- **GIVEN** a Catalogue Track, or a Track whose waveform is not built
- **THEN** it has no `durationSeconds`

#### Scenario: Album duration
- **GIVEN** an Album whose two Tracks last 252 and 120 seconds
- **THEN** its `durationSeconds` is 372

### Requirement: A Track names its Artist by id
Every Track the API returns, in a list, a search result or on its own, SHALL include `artistId` when it has an Artist, so a client can link the Artist's name to its page, and no `artistId` when it has none.

#### Scenario: A Track with an Artist
- **GIVEN** a Track by Altan
- **WHEN** a client reads it
- **THEN** it has `artist` "Altan" and the `artistId` of that Artist

#### Scenario: A Track without an Artist
- **GIVEN** a Track with no Artist
- **THEN** it has no `artistId`

### Requirement: Tracks are listed as rows
The UI track list SHALL show each Track as one row: play button, generated artwork, title above the Artist, Album, date added, duration, and the Favourite, Playlist and actions controls. The title SHALL be the most prominent text, with a second line of the Artist and, when the Track has Performances, its Dance types and first Tune names ("jig · reel · Cooley's, The Kesh +1"), truncated rather than wrapped. A row SHALL show no waveform. Colours SHALL come from the theme tokens.

#### Scenario: A row
- **GIVEN** a Track "Drowsy Maggie / The Rakes of Kildare" by "Dervish" on "Playing with Fire", 4:12 long
- **THEN** its row shows the play button, the title with "Dervish" under it, "Playing with Fire", its date added and "4:12"

#### Scenario: Tunes on the second line
- **GIVEN** a Track with the Performances "Cooley's" (reel), "The Kesh" (jig) and "Morrison's" (jig)
- **THEN** its row's second line shows the Artist, then "reel · jig" and "Cooley's, The Kesh +1"

#### Scenario: Missing details are left out
- **GIVEN** a Track with no Artist and no Album
- **THEN** its row shows no empty Artist line and a dash in the Album column

#### Scenario: No waveform in the list
- **WHEN** the Tracks page is shown
- **THEN** no row contains a waveform

#### Scenario: Playing row
- **GIVEN** a Track is loaded in the player
- **THEN** its row is highlighted and its play button is a pause button while it plays

### Requirement: List and Compact views
The Tracks page SHALL offer a List / Compact switch, remembered by the browser. List SHALL show the Dance types and first Tune names on the row's second line, and the rest of a Track's information (Owner, tags, every Tune with key and offset, comments) only in the row's expander. Compact SHALL show one line per Track with a *Tunes* column listing its Tunes' names in order, truncated rather than wrapped. Under 640px Compact SHALL behave as List.

#### Scenario: List keeps the details behind the expander
- **GIVEN** the List view and a Track with two Tunes
- **THEN** the row's second line names its Tunes, and its tags, Owner, keys and offsets show only when its expander is opened

#### Scenario: Compact shows the Tunes
- **GIVEN** the Compact view and a Track whose Performances are "Cooley's" then "The Kesh"
- **THEN** its single line shows "Cooley's · The Kesh" in the Tunes column

#### Scenario: Unresolved Performance
- **GIVEN** the Compact view and a Track whose second Performance is unresolved, listed as "Mystery Jig"
- **THEN** the Tunes column shows "Mystery Jig" in its place

#### Scenario: The choice is remembered
- **WHEN** a visitor chooses Compact and reloads the page
- **THEN** the page opens in Compact

#### Scenario: Phone
- **GIVEN** a viewport of 400px and the Compact view chosen
- **THEN** rows are shown as in List, with the Tunes on the second line

### Requirement: A row expands to its details
Activating a row's expander SHALL show, full width under the row: Owner, tags (each a filter), description, and the *Tunes* list as aligned columns of position, Tune name with Dance type, start offset, key and Identification state (key and state only when known). Notes SHALL be on a second line under the name. Sheet music and comments SHALL be behind their own toggles. Opening and closing SHALL NOT move the row's title.

#### Scenario: Open the details
- **GIVEN** a Track with Performances "Cooley's" (key Em, 0:00) and "The Kesh" (key G, 1:35.5)
- **WHEN** a visitor opens its expander
- **THEN** the *Tunes* list shows position, name, offset and key of each, with the offsets and keys aligned

#### Scenario: Narrow screen
- **GIVEN** a viewport of 400px and a Performance with a long name, key G and an Identification state
- **THEN** the name is on the first line and the offset, key and state together on the second, the state not split over two lines

#### Scenario: No layout jump
- **WHEN** a visitor opens then closes a row's expander
- **THEN** the left position of the row's title is the same before and after

### Requirement: A Performance's start offset plays from there
In a row's *Tunes* list the start offset SHALL be a button that plays the Track from that offset, starting it or moving it when already loaded. A Catalogue Track has no audio: its offsets SHALL be plain text.

#### Scenario: Play from the offset
- **GIVEN** a Track with audio whose second Performance starts at 1:35.5
- **WHEN** a visitor activates that offset
- **THEN** the Track plays from 1:35.5

#### Scenario: Track already loaded
- **GIVEN** the Track is loaded at 0:10
- **WHEN** a visitor activates the offset 1:35.5
- **THEN** playback moves to 1:35.5 and continues

#### Scenario: Catalogue Track
- **GIVEN** a Catalogue Track with Performances
- **THEN** each start offset is plain text, not a button

### Requirement: Select Tracks in a list
Every row of a Tracks list SHALL offer a checkbox, shown on hover and on focus (always on touch). Selecting a Track SHALL replace the toolbar with an action bar showing the number selected, "Add to album", "Add to playlist", "Set artist" and "Clear selection". Shift-click SHALL select the range from the last selected row. The selection SHALL be cleared by the control, by Escape, and when the list's query changes.

#### Scenario: Select
- **WHEN** a logged-in visitor ticks three rows
- **THEN** the toolbar is replaced by the action bar reading "3 selected"

#### Scenario: Range
- **GIVEN** row 1 is selected
- **WHEN** the visitor shift-clicks row 4
- **THEN** rows 1 to 4 are selected

#### Scenario: Clear
- **GIVEN** a selection
- **WHEN** the visitor presses Escape
- **THEN** nothing is selected and the toolbar returns

#### Scenario: Anonymous visitor
- **GIVEN** nobody is logged in
- **THEN** rows offer no checkbox

### Requirement: Add a selection to an Album
"Add to album" SHALL open a picker of Albums matching the typed words, with a "Create" entry for a new title whose Artist is the common Artist of the selection (asked when they differ). Choosing an Album SHALL append the selected Tracks to it and confirm how many were added. A selection that holds a Track the Account may not change SHALL be refused as a whole with a message naming it.

#### Scenario: Add to an existing Album
- **GIVEN** three selected Tracks and the Album "Arc"
- **WHEN** the visitor chooses "Arc"
- **THEN** the browser sends `POST /api/albums/{id}/tracks` with the three ids and a message says three Tracks were added

#### Scenario: Create from the selection
- **GIVEN** three selected Tracks all by "Michael McGoldrick"
- **WHEN** the visitor types "Arc (live)" and chooses "Create"
- **THEN** the Album "Arc (live)" by "Michael McGoldrick" is created and holds the three Tracks

#### Scenario: A Track that may not be moved
- **GIVEN** the selection holds a Track owned by bob and alice is not an administrator
- **WHEN** alice chooses an Album
- **THEN** no Track is added and the message names that Track

### Requirement: Edit a track in a drawer
Activating "Edit" SHALL open a drawer beside the list with the title (required), Artist and Album as fields, and the description behind an "Add a description" link. The Album field SHALL suggest existing Albums of the Artist and allow a new title. Each Performance SHALL show only its Tune and start offset; its key, notes and ABC SHALL be in a "Details" section that is closed unless one of them has a value. Saving SHALL return to the same row.

#### Scenario: Calm form
- **GIVEN** a Track with two Performances that have no key, notes or ABC
- **WHEN** alice opens "Edit"
- **THEN** the drawer shows the title, Artist, Album and, per Tune, only the start offset

#### Scenario: Details open when filled
- **GIVEN** a Performance with key D and an ABC
- **WHEN** alice opens "Edit"
- **THEN** that Performance's Details are open and the others closed

#### Scenario: Album suggestion
- **GIVEN** the Artist "Dervish" has the Album "Playing with Fire"
- **WHEN** alice types "Play" in the Album field
- **THEN** "Playing with Fire" is suggested

### Requirement: A Track has its own page
The UI SHALL provide a Track page at `/tracks/{id}` with the title, Artist (linking to its Artist page), Album (linking to its Album page), play, Favourite, Playlist, the large waveform with a marker for each Performance's start, the *Tunes* list with play-from-offset, Transcriptions behind a toggle, comments, and the player's queue as "Up next". Clicking the waveform SHALL seek the Track, or start it at that point when it is not loaded. An unknown id SHALL show "Track not found".

#### Scenario: Waveform and markers
- **GIVEN** a Track with Performances at 0:00 and 2:04 and a `READY` waveform
- **WHEN** a visitor opens its page
- **THEN** the waveform is shown with two markers at those offsets

#### Scenario: Seek on the page
- **GIVEN** the Track is loaded and 200 seconds long
- **WHEN** the visitor clicks its waveform at three quarters
- **THEN** playback continues from about 150 seconds

#### Scenario: Not found
- **WHEN** a visitor opens `/tracks/unknown`
- **THEN** the page says "Track not found"

#### Scenario: Pending waveform
- **GIVEN** the waveform is `PENDING`
- **THEN** the page shows a flat placeholder and shows the waveform once the live event announces it

### Requirement: Edit an Album
An authenticated Account SHALL change an Album's title, Artist, release date and description (all but the title and Artist optional) with `PUT /api/albums/{id}` and respond 200 with the Album, 404 when it does not exist and 400 for a blank title or Artist. Changing the title or Artist to those of another Album SHALL be refused with 409 (an Album is unique by Artist and title). `album.changed` SHALL be published.

#### Scenario: Edit the title
- **GIVEN** the Album "Arc"
- **WHEN** alice sends `PUT /api/albums/{id}` with the title "Arc (2018)"
- **THEN** the response is 200 and `GET /api/albums/{id}` returns the new title

#### Scenario: Description
- **WHEN** alice sets the description "Recorded live in Dublin"
- **THEN** `GET /api/albums/{id}` returns it, and omitting it later clears it

#### Scenario: Name taken
- **GIVEN** Michael McGoldrick has the Albums "Arc" and "Wired"
- **WHEN** alice renames "Wired" to "Arc"
- **THEN** the response is 409 and nothing changes

#### Scenario: Unauthenticated
- **WHEN** a client without credentials sends the request
- **THEN** the response is 401

### Requirement: Add Tracks to an Album
An authenticated Account SHALL append existing Tracks to an Album with `POST /api/albums/{id}/tracks` (body `{ "trackIds": [...] }`), responding 204. A Track already on another Album SHALL move to this one. Each Track SHALL be one the Account may change (its Owner, or an administrator), otherwise the whole request is refused with 403. An unknown Album or Track gives 404. Appended Tracks take the next positions in the given order.

#### Scenario: Append
- **GIVEN** an Album with two Tracks
- **WHEN** alice sends three of her Track ids
- **THEN** the response is 204 and the Album lists five Tracks, the new ones last in the given order

#### Scenario: Move from another Album
- **GIVEN** alice's Track is on "Wired"
- **WHEN** she adds it to "Arc"
- **THEN** it is on "Arc" only, and "Wired" closes the gap in its positions

#### Scenario: A Track of someone else
- **GIVEN** a Track owned by bob
- **WHEN** alice, who is not an administrator, adds it to an Album
- **THEN** the response is 403 and no Track of the request moved

### Requirement: Arrange the Tracks of an Album
An authenticated Account SHALL set an Album's Tracks with `PUT /api/albums/{id}/tracks` (body: the Track ids in the new order). Omitted Tracks that have audio SHALL leave the Album; omitted Catalogue Tracks SHALL be deleted. Reordering alone SHALL be open to any authenticated Account; adding or removing a Track needs the right to change it. A request that names a Track twice or a Track that exists nowhere SHALL be 400.

#### Scenario: Reorder
- **GIVEN** an Album with the Tracks A, B, C
- **WHEN** alice sends C, A, B
- **THEN** the response is 204 and `GET /api/albums/{id}` lists C, A, B with positions 1, 2, 3

#### Scenario: Remove a Track with audio
- **WHEN** alice sends the list without her Track B
- **THEN** B stays in the collection with no Album

#### Scenario: Remove a Catalogue Track
- **WHEN** a Catalogue Track is omitted
- **THEN** it is deleted

#### Scenario: Duplicate id
- **WHEN** the body names a Track twice
- **THEN** the response is 400 and the Album is unchanged

### Requirement: An Album has a cover
An authenticated Account SHALL set an Album's cover with `PUT /api/albums/{id}/cover` (an image sent as the body, JPEG, PNG or WebP, at most 2 MB) and remove it with `DELETE /api/albums/{id}/cover`. The type SHALL be checked from the bytes, not from the declared content type. The cover becomes declared; removing it leaves the generated gradient. Refusals: 400 not an image or of another type, 413 too large, 404 unknown Album, 401.

#### Scenario: Upload a cover
- **WHEN** alice sends a JPEG of 300 KB to `PUT /api/albums/{id}/cover`
- **THEN** the response is 204, `GET /api/albums/{id}` has a `coverUrl` and `coverSource` `declared`, and `GET /api/albums/{id}/cover` serves it

#### Scenario: Not an image
- **WHEN** alice sends a text file declared as `image/jpeg`
- **THEN** the response is 400 and the cover is unchanged

#### Scenario: Too large
- **WHEN** alice sends an image of 3 MB
- **THEN** the response is 413

#### Scenario: Remove
- **GIVEN** an Album with a found cover
- **WHEN** alice sends `DELETE /api/albums/{id}/cover`
- **THEN** the Album has no cover and no source

### Requirement: Search the net for an Album
The Album page and the Album edit dialog SHALL offer "Search the net" to an authenticated Account when the Album has an Artist and a title. It SHALL call `POST /api/albums/{id}/enrich`, show it is busy, then say what was found (or that nothing was, or that some sources could not be reached) and show the new Catalogue Tracks. The "Add an album" page SHALL offer the same as a choice, on by default, once the Album is created.

#### Scenario: Search from the Album page
- **GIVEN** alice is on the page of "At the End of the Day" by "Dervish", which has no Tracks
- **WHEN** she activates "Search the net" and the server finds eight tracks, six with Tunes
- **THEN** the page says it found eight tracks, six with tunes, and lists them as "No audio yet"

#### Scenario: Not enough to search
- **GIVEN** an Album with no Artist
- **THEN** "Search the net" is disabled with the reason

#### Scenario: Nothing found
- **WHEN** the server answers that nothing was found
- **THEN** the page says so and the Album is unchanged

#### Scenario: A source unreachable
- **WHEN** the answer lists an unreachable source
- **THEN** the page says that source could not be reached, besides what was found

#### Scenario: Anonymous visitor
- **GIVEN** nobody is logged in
- **THEN** the page offers no "Search the net"

#### Scenario: While adding an album
- **GIVEN** alice leaves the choice on when she creates "Wired" by "Michael McGoldrick"
- **THEN** after the Album is created the page shows its found tracks

### Requirement: A found bio is credited
The Artist page SHALL show the bio with its origin: a bio from Wikipedia SHALL carry "From Wikipedia" linking to the article and naming its licence (CC BY-SA), a generated bio SHALL be marked "Generated from the details", and a declared bio SHALL carry no mark. Editing the bio in the dialog SHALL make it declared and remove the mark.

#### Scenario: Wikipedia extract
- **GIVEN** an Artist whose bio came from Wikipedia
- **THEN** the page shows it with "From Wikipedia (CC BY-SA)" linking to the article

#### Scenario: Generated
- **GIVEN** a generated bio
- **THEN** the page marks it "Generated from the details" on a line below the bio, in text of at least 12 px

#### Scenario: Edited
- **WHEN** alice rewrites a generated bio and saves
- **THEN** the page shows it with no mark, and a later enrichment leaves it

### Requirement: Search the net for an Artist
The Artist page and the Artist edit dialog SHALL offer "Search the net" to an authenticated Account. Activating it SHALL call `POST /api/artists/{id}/enrich`, show that it is busy, then say which details were filled and which source found each, leaving the others empty and editable. Details that were found SHALL be marked with their source in the dialog and on the page.

#### Scenario: Fill the gaps
- **GIVEN** an Artist with no origin and no instruments
- **WHEN** alice activates "Search the net" and the answer fills the origin
- **THEN** the page shows the origin marked as found by its source, and the instruments still empty with "+ Add…"

#### Scenario: Nothing found
- **WHEN** the answer fills nothing
- **THEN** the page says nothing was found

#### Scenario: Declared details are kept
- **GIVEN** an Artist whose origin alice wrote
- **THEN** it is not marked as found after the search

### Requirement: Imported audio takes the place of a Catalogue Track
An upload sent with `matchCatalogue` true, whose Artist and Album are known, SHALL take the place of the one Catalogue Track of that Album without audio whose title equals the upload's title, ignoring case, punctuation, surrounding whitespace and a leading track number. The audio SHALL be attached to that Catalogue Track and no separate Track created; the response SHALL be 201 with that Track. With no match, or several, the upload SHALL be a Track of its own as usual.

#### Scenario: Takes the place
- **GIVEN** the Album "Arc" by "Michael McGoldrick" has the Catalogue Track "Five and Drive"
- **WHEN** an upload titled "01 Five and Drive" by that Artist on that Album is sent with `matchCatalogue` true
- **THEN** the Catalogue Track now has the audio and the Album still has one Track of that title

#### Scenario: Two candidates
- **GIVEN** two Catalogue Tracks of the Album match the title
- **THEN** the upload is a separate Track

#### Scenario: Not asked for
- **WHEN** the same upload is sent without `matchCatalogue`
- **THEN** it is a separate Track and the suggestion of Catalogue Tracks applies as before

### Requirement: A directory import takes the place of Catalogue Tracks
Each file of a directory import SHALL be sent with `matchCatalogue` true, so that audio lands on the Catalogue Tracks that an earlier search found, and the item SHALL say so ("Added to the Album's track 3") when it did.

#### Scenario: Files land on found tracks
- **GIVEN** the Album "Arc" has eleven Catalogue Tracks found by a search
- **WHEN** alice imports its eleven files
- **THEN** the Album ends with eleven Tracks that have audio and no "No audio yet" row

#### Scenario: Message
- **WHEN** a file takes the place of a Catalogue Track
- **THEN** its queue item says so

### Requirement: Search the net for a Track
A Track's expander SHALL offer "Search the net" to an authenticated Account, calling `POST /api/tracks/{id}/enrich` and showing what was found when the page refreshes through the live update.

#### Scenario: Track
- **GIVEN** alice opens the expander of a Track with no Album
- **WHEN** she activates "Search the net"
- **THEN** the Track shows its Album once found, through the live update

### Requirement: The Track page leads to its Set
The Track page SHALL show, beside play, an "Open set" link to the Set the Track records when it has one, with the Set's name in the header; when it has none because a Performance is unresolved it SHALL show that action disabled with the reason "Resolve every tune to get a set". Each Tune of the *Tunes* list SHALL link to its Tune page and to "Sets with this tune" (`/sets?tuneId=`, the Sets page filtered on that Tune). No Set SHALL be created or changed from the page.

#### Scenario: Track with a Set
- **GIVEN** a Track whose Performances are all resolved
- **THEN** its page shows "Open set", and activating it goes to that Set's page

#### Scenario: Unresolved Performance
- **GIVEN** a Track whose second Performance is unresolved
- **THEN** "Open set" is disabled with "Resolve every tune to get a set"

#### Scenario: Sets with this tune
- **WHEN** the visitor activates "Sets with this tune" on "The Kesh"
- **THEN** the browser goes to the Sets page filtered on that Tune

### Requirement: Count the Tracks of several Tunes or Sets
The track module SHALL serve `GET /api/tunes/track-counts` and `GET /api/sets/track-counts`, public, taking repeated `id` parameters and answering a JSON object mapping each id to its number of Tracks (distinct Tracks with a resolved Performance of the Tune, Catalogue Tracks included; Tracks recording the Set), 0 when none or unknown, in one grouped query. More than 100 distinct ids SHALL be refused with 400.

#### Scenario: Counts of several Tunes
- **GIVEN** "The Kesh" in a Track that holds it twice and in a Catalogue Track, plus an unresolved Performance, and a Tune never recorded
- **WHEN** a visitor requests `/api/tunes/track-counts?id=<kesh>&id=<unused>&id=unknown`
- **THEN** the answer is `{"<kesh>": 2, "<unused>": 0, "unknown": 0}`

#### Scenario: Counts of several Sets
- **GIVEN** a Set recorded by one Track
- **WHEN** a visitor requests `/api/sets/track-counts?id=<set>&id=unknown`
- **THEN** the answer maps the Set to 1 and "unknown" to 0

#### Scenario: Too many ids
- **WHEN** a visitor requests the counts of 101 distinct ids
- **THEN** the answer is 400

### Requirement: Controls can be used by everyone
Every control of the new screens SHALL be keyboard operable with a visible focus ring. Icon-only controls SHALL be named by action and target ("More actions for Cooley's"), and a play-from-offset control by Tune and time ("Play The Kesh from 2:04"). Targets SHALL be at least 44 px (36 px in a Compact row). Headings SHALL not skip a level, filled controls with text SHALL use `accent-strong` (`accent` is for icons and large text), and text SHALL be at least 12 px.

#### Scenario: Named icon button
- **GIVEN** the row of the Track "Drowsy Maggie"
- **THEN** its heart, plus and menu controls are named "Add Drowsy Maggie to favourites", "Add Drowsy Maggie to a playlist" and "More actions for Drowsy Maggie"

#### Scenario: Play from an offset
- **WHEN** a screen reader reaches the offset control of the second Tune of a Track
- **THEN** it reads "Play The Rakes of Kildare from 2:04"

#### Scenario: Heading levels
- **WHEN** the Track page, the Artist page or the Import page is shown
- **THEN** its sections are h2 under the page's h1, with no skipped level

#### Scenario: Accent fills
- **WHEN** a filled button or avatar carries text
- **THEN** its background is `accent-strong`, which `palette.test.ts` checks against white

### Requirement: Empty and failed states are shown
The Tracks, Albums, Artists and Sets pages SHALL show a message and the next step when the collection is empty ("No tracks yet. Upload or import audio") and "No results for <query>" with "Clear filters" when a search finds nothing; an Artist with no Albums SHALL show "No albums yet" with "Search the net" for an Account. A failed upload or Identification SHALL keep its row with the reason and a "Retry" action, and a waveform that is loading SHALL show the placeholder of "Seek within the track".

#### Scenario: Empty collection
- **GIVEN** no Tracks exist
- **THEN** the Tracks page shows "No tracks yet" with Upload and Import actions

#### Scenario: No results
- **WHEN** a search finds no Track
- **THEN** the page shows "No results for \"xyz\"" and a "Clear filters" action

#### Scenario: Artist without Albums
- **GIVEN** an Artist with no Album
- **THEN** its page shows "No albums yet"

#### Scenario: Failed upload
- **GIVEN** an upload of a file the server refuses
- **THEN** the import queue keeps its row with the refusal and a "Retry" action

#### Scenario: Failed identification
- **GIVEN** the identification service is unreachable for a Track (it has `identificationFailed` true)
- **THEN** its row says "Identification failed" with "Retry", and the Track stays playable
- **AND** "Retry" asks for a re-run (`POST /api/tracks/{id}/identification`), after which the message is gone until the run fails again

### Requirement: Delete an Album
An authenticated Account SHALL delete an Album with `DELETE /api/albums/{id}`, responding 204. Tracks with audio SHALL stay, with no Album; Catalogue Tracks SHALL be deleted. An unknown Album is 404.

#### Scenario: Delete
- **GIVEN** an Album with one Track with audio and one Catalogue Track
- **WHEN** alice deletes it
- **THEN** the response is 204, the Track with audio remains with no Album and the Catalogue Track is gone

#### Scenario: Confirmation
- **WHEN** alice chooses "Delete album" in the editor
- **THEN** a confirmation says "Delete Arc? Its 7 tracks stay in Tracks" (or how many Catalogue Tracks go) and nothing is sent until she confirms

### Requirement: Albums are shown as a cover grid
The Albums page SHALL show Albums as a grid of covers (the generated gradient when there is none) with title, year and Artist, a filter by title or Artist, and the chips All, Complete and Missing audio. A card SHALL carry a badge when some of its Tracks lack audio ("3 of 8 with audio") or none has it ("No audio yet"), and a play button on hover. It SHALL load a page at a time and follow `album.changed`.

#### Scenario: Missing audio filter
- **GIVEN** the Album "Frankie Goes to Town" has only Catalogue Tracks
- **WHEN** the visitor chooses "Missing audio"
- **THEN** it is listed with its "No audio yet" badge, and an Album whose Tracks all have audio is not

#### Scenario: Play an Album
- **WHEN** the visitor activates a card's play button
- **THEN** the Album's playable Tracks are queued in order and the first plays

### Requirement: The Album page
The Album page SHALL show the cover, title, Artist (linking to its page), year, number of Tracks, duration and how many lack audio, then the Tracks in order as rows with their Tunes. A Catalogue Track SHALL be a dashed row marked "No audio yet" with an "Attach audio" control for an authenticated Account. When the Album has a description it SHALL be shown under the header. "Edit album" and "Add tracks" SHALL open the Album edit dialog for an authenticated Account.

#### Scenario: Placeholder row
- **GIVEN** an Album whose fifth Track is a Catalogue Track
- **THEN** its row is dashed, reads "No audio yet" and offers "Attach audio" to alice

#### Scenario: Anonymous visitor
- **GIVEN** nobody is logged in
- **THEN** the page offers no "Edit album", "Add tracks" or "Attach audio"

### Requirement: Edit an Album in a dialog
"Edit album" SHALL open a dialog with *Name & details* (title, Artist, release date, description, and a "Change cover" control with "Remove cover") and a *Tracks* tab. The Tracks tab SHALL list the Album's Tracks with a drag handle (and move up / down buttons for keyboard use) and a remove control, offer the current selection and a search of all Tracks to add, and apply everything on Save. Cancel SHALL change nothing. "Delete album" SHALL ask for confirmation.

#### Scenario: Reorder and save
- **GIVEN** the dialog open on an Album with three Tracks
- **WHEN** alice moves the third up and saves
- **THEN** the browser sends the new order with `PUT /api/albums/{id}/tracks` and the page lists it

#### Scenario: Keyboard
- **WHEN** alice focuses a Track's "Move up" button and activates it
- **THEN** the Track moves up and the move is announced

#### Scenario: Add from the selection
- **GIVEN** three Tracks selected on the Tracks page
- **WHEN** alice opens "Add tracks"
- **THEN** the three are offered with an "Add" control each

#### Scenario: Change the cover
- **WHEN** alice chooses an image with "Change cover" and saves
- **THEN** the image is sent with `PUT /api/albums/{id}/cover` and the page shows it

#### Scenario: Cancel
- **WHEN** alice removes a Track and cancels
- **THEN** no request is sent

### Requirement: An Artist has details
An Artist SHALL carry optional `origin` (text), `activeSince` (year), `instruments` (names, unique ignoring case), `bio` (text) and `website` (an http or https URL). Any authenticated Account SHALL set them with `PUT /api/artists/{id}/profile`: 200 with the Artist, 404 when unknown, 400 for an invalid year or URL; an absent field clears it. `artist.changed` SHALL be published.

#### Scenario: Complete the details
- **GIVEN** an Artist "Michael McGoldrick" with no details
- **WHEN** alice sets origin "Manchester", activeSince 1990 and instruments "flute" and "uilleann pipes"
- **THEN** `GET /api/artists/{id}` returns them

#### Scenario: Invalid website
- **WHEN** alice sets the website "javascript:alert(1)"
- **THEN** the response is 400

#### Scenario: Clear a field
- **GIVEN** an Artist with a bio
- **WHEN** the request omits the bio
- **THEN** the Artist has no bio

### Requirement: The Artist shows its details and counts
`GET /api/artists/{id}` SHALL return the details with the counts `trackCount`, `albumCount` and `tuneCount`.

#### Scenario: Counts
- **GIVEN** an Artist with two Tracks on one Album and three distinct Tunes
- **THEN** `GET /api/artists/{id}` returns `trackCount` 2, `albumCount` 1 and `tuneCount` 3

### Requirement: An Artist has a photo
An authenticated Account SHALL set an Artist's photo with `PUT /api/artists/{id}/photo` and remove it with `DELETE /api/artists/{id}/photo`, under the same rules as an Album cover (JPEG, PNG or WebP checked from the bytes, at most 2 MB). `GET /api/artists/{id}` SHALL return `photoUrl` and its source, and `GET /api/artists/{id}/photo` SHALL serve it without authentication.

#### Scenario: Upload a photo
- **WHEN** alice sends a PNG to `PUT /api/artists/{id}/photo`
- **THEN** the response is 204 and `GET /api/artists/{id}/photo` serves it

#### Scenario: No photo
- **GIVEN** an Artist with no photo
- **THEN** `GET /api/artists/{id}/photo` responds 404 and `photoUrl` is absent

### Requirement: Details record where they come from
Every Artist detail (origin, active since, instruments, bio, website, photo), a Band member's years and an Album's description SHALL record whether it was declared by an Account or found by a named source, and the representations SHALL expose it (`detailSources`: field to source). A value an Account sets or changes SHALL become declared; a value found by a source SHALL fill only an empty value or one found by a lower-priority source, never a declared one.

#### Scenario: Edit makes it declared
- **GIVEN** an Artist whose origin was found by a source
- **WHEN** alice changes the origin
- **THEN** `detailSources` says `origin` is `declared`

#### Scenario: Found value does not replace a declared one
- **GIVEN** an Artist whose bio alice wrote
- **WHEN** a source finds a bio for it
- **THEN** alice's bio remains

#### Scenario: Found value fills an empty one
- **GIVEN** an Artist with no origin
- **WHEN** a source finds one
- **THEN** the Artist has it, marked with that source

### Requirement: A Band's members have years
`PUT /api/artists/{id}/members` SHALL also accept each member as an object `{ "name": "...", "from": 2003, "until": 2008 }` with `from` and `until` optional years (`until` not before `from`, else 400), next to the plain names it accepts already. `GET /api/artists/{id}` SHALL return each member with its years, and a Musician's `bands` likewise.

#### Scenario: Members with years
- **WHEN** alice sets the members of "Lúnasa" to Michael McGoldrick from 2003 until 2008
- **THEN** `GET /api/artists/{id}` of the Band lists him with `from` 2003 and `until` 2008, and his own `bands` list "Lúnasa" with the same years

#### Scenario: Years before
- **WHEN** a member has `from` 2008 and `until` 2003
- **THEN** the response is 400 and the members are unchanged

#### Scenario: Plain names still work
- **WHEN** alice sends the members as names only
- **THEN** they become members with no years

### Requirement: Set the Artist of several Tracks
An authenticated Account SHALL set the Artist of several Tracks at once with `PATCH /api/tracks` (body `{ "trackIds": [...], "artist": "<name>" }`), responding 204. The name resolves like any Artist name (matched ignoring case and whitespace, created on first use); a blank name is 400. Each Track SHALL be one the Account may change, otherwise the whole request is 403 and no Track changes; an unknown Track is 404.

#### Scenario: Set the Artist
- **GIVEN** three of alice's Tracks with no Artist
- **WHEN** she sends their ids with the artist "Dervish"
- **THEN** the response is 204 and the three Tracks have the Artist "Dervish"

#### Scenario: A Track of someone else
- **GIVEN** one of the Tracks is bob's and alice is not an administrator
- **THEN** the response is 403 and none of the Tracks changed

### Requirement: Set the Artist of a selection
"Set artist" on the action bar SHALL ask for an Artist name (suggesting existing Artists), send it with `PATCH /api/tracks` and confirm how many Tracks changed; a 403 SHALL be shown as for "Add to album".

#### Scenario: Edit the Artist of a selection
- **GIVEN** three selected Tracks
- **WHEN** the visitor chooses "Set artist", types "Dervish" and confirms
- **THEN** the three rows show "Dervish" and a message says three Tracks changed

### Requirement: List Artists
`GET /api/artists` SHALL list Artists, without authentication, as pages with a cursor, each with its id, name, kind, instruments, origin, counts and `completeness` (the share of kind, instruments, origin, activeSince and bio that are set). It SHALL accept `q` (name, ignoring case), `kind` (`musician`, `band` or `none`), `instrument`, `needsInfo` (true for Artists with completeness under one half) and `sort` (`tracks`, `albums`, `tunes` or `name`, default `tracks`).

#### Scenario: Filter by kind
- **GIVEN** a Band, a Musician and an unclassified Artist
- **WHEN** a client lists with `kind=none`
- **THEN** only the unclassified Artist is returned

#### Scenario: Needs info
- **GIVEN** an Artist with only a kind and another with every field
- **WHEN** a client lists with `needsInfo=true`
- **THEN** only the first is returned

#### Scenario: Sort by tracks
- **GIVEN** Artists with 3 and 5 Tracks
- **WHEN** a client lists with the default sort
- **THEN** the one with 5 Tracks comes first

#### Scenario: Paging
- **GIVEN** more Artists than a page
- **THEN** the response carries a `nextCursor` and following it returns the next Artists without repeating any

### Requirement: The Artist's Albums and Tracks
`GET /api/artists/{id}/albums` SHALL list the Albums of an Artist, newest first, and `GET /api/artists/{id}/tracks` SHALL list its Tracks as pages, most recent first, each with its Performances. `GET /api/artists/{id}` SHALL also return `topTunes`, the Tunes it plays in most Tracks, at most ten, with their counts. All three need no authentication; an unknown Artist is 404.

#### Scenario: Albums of an Artist
- **GIVEN** Michael McGoldrick has the Albums "Arc" (2018) and "Wired" (2005)
- **WHEN** a client asks for his Albums
- **THEN** "Arc" comes before "Wired"

#### Scenario: Top Tunes
- **GIVEN** "The Kesh" is in four of an Artist's Tracks and "Cooley's" in two
- **THEN** `topTunes` lists "The Kesh" with 4 first, then "Cooley's" with 2

### Requirement: Browse Artists in the UI
The UI SHALL provide an Artists page at `/artists` (also in the main navigation) with the filter chips All, Bands, Musicians, Unclassified and Needs info, a name and instrument filter, a sort, and rows with the photo or an initials avatar, name, instruments and origin, kind, counts and a profile bar; an Artist with little known SHALL show "Complete details →". It SHALL load a page at a time and follow `artist.changed`.

#### Scenario: Needs info queue
- **WHEN** a visitor chooses "Needs info"
- **THEN** only Artists with little known are listed, each with "Complete details →"

#### Scenario: Open an Artist
- **WHEN** a visitor follows an Artist's name
- **THEN** the browser goes to its page

### Requirement: The Artist page
The Artist page at `/artists/{id}` SHALL show the photo (initials when there is none), the name, kind, counts, play and shuffle (playing the Artist's Tracks), the Albums as covers, the Tracks, most recent first, as rows with their Tunes, the Tunes it plays most, an *About* card with the details (each empty one as "+ Add…" for an authenticated Account), and "Member of" for a Musician or "Members" for a Band. An Artist name anywhere in the UI SHALL link to this page.

#### Scenario: Empty detail
- **GIVEN** an Artist with no bio and alice logged in
- **THEN** *About* shows "+ Add a short bio"

#### Scenario: Anonymous visitor
- **GIVEN** nobody is logged in
- **THEN** the page offers no "Edit details" and no "+ Add…"

#### Scenario: Band
- **GIVEN** a Band with two members
- **THEN** the page shows "Members" listing them, each linking to its page

### Requirement: Edit an Artist's details in a dialog
"Edit details" SHALL open a dialog with photo (change and remove), name, kind (unclassified, Musician, Band), origin, active since, instruments (added and removed one at a time), bio, website and the bands or members (each with optional years). Saving SHALL send the changed name (`/name`), the kind, the details, and a Musician's bands (`PUT /api/artists/{id}/bands`) or a Band's members (`/members`). A refusal (409 or 400) SHALL be shown at its field with the dialog kept open.

#### Scenario: Save
- **GIVEN** alice opens the dialog on an Artist
- **WHEN** she adds the instrument "flute" and saves
- **THEN** `PUT /api/artists/{id}/profile` is sent and the page shows "flute"

#### Scenario: Search from the dialog
- **WHEN** alice activates "Search the net" in the dialog
- **THEN** the fields that were empty are filled and marked with their source, and the fields she changed are not overwritten

#### Scenario: Photo and years
- **WHEN** alice chooses a photo, sets a Band member's years 2003 and 2008, and saves
- **THEN** the photo is sent with `PUT /api/artists/{id}/photo`, the years with the members call, and the page shows both

#### Scenario: A Musician's bands
- **GIVEN** alice opens the dialog on the Musician "Michael McGoldrick"
- **WHEN** she adds the band "Lúnasa" with the years 2003 and 2008, removes "Flook", and saves
- **THEN** `PUT /api/artists/{id}/bands` is sent with `{"bands": [{"name": "Lúnasa", "from": 2003, "until": 2008}]}` and the page shows "Member of" "Lúnasa"
- **AND** a 409 or 400 answer is shown at the bands field with the dialog kept open

#### Scenario: Kind refused
- **GIVEN** a Band with members
- **WHEN** alice chooses "Musician" and saves
- **THEN** the dialog stays open with the 409 message at the kind field

### Requirement: Rename an Artist
Any Account SHALL be able to rename an Artist with `PUT /api/artists/{id}/name` and a body `{name}`. The name SHALL be trimmed, not blank and at most 200 characters (400 otherwise), and SHALL NOT be another Artist's name ignoring case and surrounding whitespace (409 otherwise); an Artist MAY keep its own name or change only its case or spacing. The rename SHALL be announced as `ArtistChanged` with origin `ACCOUNT`. Its Tracks, Albums and search results SHALL show the new name.

#### Scenario: Rename and announce
- **GIVEN** alice is logged in and the Artist "Lunasa" has the Track "Morning Dew" on the Album "Sirius"
- **WHEN** she sends `PUT /api/artists/{id}/name` with ` Lúnasa `
- **THEN** the answer is 200 with the name "Lúnasa"
- **AND** `ArtistChanged` is published with origin `ACCOUNT` and the name "Lúnasa"

#### Scenario: The new name shows everywhere
- **GIVEN** the Artist "Lunasa" was renamed "Lúnasa"
- **THEN** `GET /api/tracks/{id}` of "Morning Dew" and `GET /api/albums` show the Artist "Lúnasa"
- **AND** shortly after, searching Tracks for "morning" and Albums for "sirius" shows the Artist "Lúnasa"

#### Scenario: Name already taken
- **GIVEN** the Artists "Lunasa" and "Altan"
- **WHEN** alice renames "Lunasa" to ` altan `
- **THEN** the answer is 409 and the Artist is still named "Lunasa"

#### Scenario: Its own name in another case
- **WHEN** alice renames "Lunasa" to "LUNASA"
- **THEN** the answer is 200 and the Artist is named "LUNASA"

#### Scenario: Blank or too long
- **WHEN** alice renames an Artist to a blank name, no name, or a name of 201 characters
- **THEN** the answer is 400 and the name is unchanged

#### Scenario: Unknown Artist or no Account
- **WHEN** a rename names no Artist, or is sent without an Account
- **THEN** the answer is 404, or 401

#### Scenario: Kind-only request unchanged
- **GIVEN** the Band "Lunasa"
- **WHEN** alice sends `PUT /api/artists/{id}` with `{"kind": null}`
- **THEN** the Artist is unclassified and keeps its name
- **AND** a rename leaves the kind as it is

### Requirement: Set a Musician's Bands
Any Account SHALL be able to replace the Bands an Artist belongs to with `PUT /api/artists/{id}/bands` and `{bands: [{name, from, until}]}`, mirroring `/members`: an empty list leaves none, a Band left keeps its other members, names are matched, created and validated like members and become Bands, and an unclassified Artist becomes a Musician. Memberships SHALL be declared. The Artist and each Band whose members changed SHALL be announced once as `ArtistChanged` with origin `ACCOUNT`.

#### Scenario: Set bands with years
- **GIVEN** alice is logged in, the Musician "Michael McGoldrick" is a member of "Flook", and the Band "Lúnasa" has the member "Kevin Crawford"
- **WHEN** she sends `PUT /api/artists/{id}/bands` with `[{"name": " lúnasa ", "from": 2003, "until": 2008}, {"name": "Capercaillie"}]`
- **THEN** the answer is 200 and `GET /api/artists/{id}` lists the bands "Capercaillie" and "Lúnasa" 2003 to 2008
- **AND** `GET` of "Lúnasa" lists the members "Kevin Crawford" and "Michael McGoldrick" 2003 to 2008, and "Flook" no longer lists him

#### Scenario: A new band is created
- **GIVEN** no Artist is named "Capercaillie"
- **WHEN** alice names "Capercaillie" among a Musician's bands
- **THEN** the Artist "Capercaillie" exists as a Band whose kind is declared, with the Musician as member

#### Scenario: The Musician and its Bands are announced
- **WHEN** alice sets the bands of "Michael McGoldrick" from "Flook" and "Lúnasa" 2003 to 2008 to "Lúnasa" 2003 to 2008 and "Capercaillie"
- **THEN** `ArtistChanged` with origin `ACCOUNT` is published once for "Michael McGoldrick", "Flook" and "Capercaillie"
- **AND** not for "Lúnasa", whose members did not change

#### Scenario: An empty list leaves no band
- **WHEN** alice sends an empty list for a Musician in "Lúnasa"
- **THEN** the Musician has no band and "Lúnasa" keeps its other members

#### Scenario: A Band has no bands
- **GIVEN** the Band "Lúnasa"
- **WHEN** alice sends `PUT /api/artists/{id}/bands` for it
- **THEN** the answer is 409

#### Scenario: A Musician is not a band
- **GIVEN** the Musician "Kevin Crawford"
- **WHEN** alice names "Kevin Crawford" among another Musician's bands
- **THEN** the answer is 409 and nothing is stored

#### Scenario: Its own name
- **WHEN** alice names "michael mcgoldrick" among the bands of "Michael McGoldrick"
- **THEN** the answer is 400

#### Scenario: Bad years
- **WHEN** alice sends a band with the years 2008 to 2003, or a year that is not one
- **THEN** the answer is 400 with the message a Band's members get, and the bands are unchanged

#### Scenario: Unknown Artist or no Account
- **WHEN** the request names no Artist, or is sent without an Account
- **THEN** the answer is 404, or 401

## MODIFIED Requirements

### Requirement: Edit a track from the UI
Activating "Edit" on a track SHALL open a drawer with its title, description, Artist and Album, of which only the title is required. Saving SHALL send the edit with the CSRF token and show the updated track in the list as soon as the server accepts it. Cancelling SHALL leave the track unchanged. A rejected edit SHALL show an error and keep the track as it was.

#### Scenario: Save an edit
- **GIVEN** alice is logged in and the list shows her track "Knees Up"
- **WHEN** alice activates "Edit" on it, changes the title to "Knees Up (live)" and saves
- **THEN** the browser sends `PUT /api/tracks/{id}` with the new metadata and the `X-XSRF-TOKEN` header
- **AND** the list shows "Knees Up (live)" in place of "Knees Up"

#### Scenario: Save an edit with the description emptied
- **GIVEN** alice is editing her track "Knees Up", which has a description
- **WHEN** alice empties the description and saves
- **THEN** the browser sends the edit and the list shows the track without a description

#### Scenario: Cancel an edit
- **GIVEN** alice is editing her track "Knees Up"
- **WHEN** alice changes the title and cancels
- **THEN** no request is sent and the list still shows "Knees Up"

#### Scenario: Edit rejected
- **GIVEN** alice is editing her track "Knees Up"
- **WHEN** alice saves and the server answers 403 Forbidden
- **THEN** an error message is shown
- **AND** the list still shows "Knees Up"

### Requirement: Albums pages
The UI SHALL provide an Albums page showing Albums as a cover grid and an Album page listing its Tracks in order, each marked "No audio yet" when it is a Catalogue Track and linking to its Tunes. Both SHALL be reachable by keyboard and update on Live updates.

#### Scenario: Browse an Album
- **WHEN** the Album page of "At the End of the Day" is opened
- **THEN** its Tracks are listed in order, those without audio marked "No audio yet"

### Requirement: Import a directory from the UI
The upload page SHALL let the Account choose a directory. Every file of the directory (subfolders included) with a supported audio extension SHALL become a queue item; other files SHALL be ignored and counted in a note. Items SHALL upload one at a time, in the directory's order. Each item SHALL show its status: waiting, uploading with a progress bar, done, cancelled, failed or rejected with the reason, or skipped as a duplicate. A file over 100 MB or of an unsupported format SHALL be rejected before sending with the same message the single upload shows. The import SHALL offer an Artist and an Album for the whole batch, an Artist and an Album per folder group, and an Artist and an Album per file, each more specific value overriding the broader one and a field left empty inheriting it; the fields SHALL be editable until the file starts uploading. None of these fields SHALL be required: the import SHALL start with all of them empty, and a file with no value is sent without `artist` and `album`, leaving them to its tags and its folder hint. Each item sends the `artist` and `album` it resolves to, else the `albumHint` of its folder name, and `sessionRecording` according to the batch setting and its own override.

#### Scenario: Directory queued
- **GIVEN** alice is on the upload page
- **WHEN** alice chooses a directory with three mp3 files and a `cover.jpg`
- **THEN** three items are queued and wait for "Import", which starts the first while the others wait
- **AND** a note says that one file was ignored

#### Scenario: One at a time
- **GIVEN** a queue of three items
- **WHEN** the first finishes
- **THEN** the second starts, and never more than one request is in flight

#### Scenario: Rejected item
- **WHEN** a queued file is over 100 MB
- **THEN** its item shows it as rejected with the file too large message, nothing is sent for it, and the queue goes on

#### Scenario: Cancel and retry
- **GIVEN** an item is uploading
- **WHEN** alice cancels it
- **THEN** its request is aborted and it shows as cancelled with a "Retry" control, and the queue goes on
- **AND** activating "Retry" on a cancelled or failed item queues it again

#### Scenario: Duplicate warning
- **GIVEN** the server answers 409 for an item
- **THEN** the item shows as skipped, with a warning that a Track with the same audio exists and a link to it
- **AND** "Upload anyway" resends it with `allowDuplicate` true

#### Scenario: Session recording declared for the batch
- **GIVEN** alice ticks "These are Session recordings" for the batch and clears it for one item
- **THEN** every item but that one is sent with `sessionRecording` true

#### Scenario: Folder name hint
- **WHEN** alice imports the directory "Live at Doolin" with files in it and gives no Album
- **THEN** each file is sent with `albumHint` "Live at Doolin", and no `album`

#### Scenario: Artist and Album for the batch
- **WHEN** alice sets the batch Artist "Michael McGoldrick" and Album "Arc" and imports eleven files
- **THEN** each file is sent with `artist` "Michael McGoldrick" and `album` "Arc", and the eleven Tracks are on one Album

#### Scenario: Override one file
- **GIVEN** a batch Album "Arc"
- **WHEN** alice sets the Album of one waiting file to "Arc (live)"
- **THEN** that file is sent with `album` "Arc (live)" and the others with "Arc"

#### Scenario: Nothing filled in
- **WHEN** alice chooses a directory and starts the import without filling any Artist or Album
- **THEN** the import starts, and each file is sent with no `artist` and no `album`, only the `albumHint` of its folder

#### Scenario: Suggest from the folder
- **GIVEN** a directory named "Michael McGoldrick – Arc (2018)"
- **THEN** the import offers "Use it" to fill the batch Artist and Album, and fills nothing by itself

#### Scenario: Locked once uploading
- **GIVEN** an item is uploading
- **THEN** its Artist and Album fields are read-only

## REMOVED Requirements

### Requirement: Track card title hierarchy
**Reason**: Tracks are listed as rows; the title/meta/tune-preview card layout is replaced by "Tracks are listed as rows" and "List and Compact views".
**Migration**: Owner, Album and Tune count move to the row's expander; the Tune preview becomes the Compact view's *Tunes* column.

### Requirement: Track card layout
**Reason**: There is no card any more; artwork and the "More"/"Less" toggle are defined by "Tracks are listed as rows" and "A row expands to its details".
**Migration**: The no-layout-jump and full-width expectations carry over to "A row expands to its details".

### Requirement: Track card Performances grid
**Reason**: The grid moves into the row's expander.
**Migration**: Its scenarios are carried by "A row expands to its details" (columns, play from the offset, Catalogue Track, narrow screen), with identical behaviour.
