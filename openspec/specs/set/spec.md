# set Specification

## Purpose
Sets of Tunes: one shared Set per distinct ordered list of Tunes, created, listed and viewed through the API and the UI.

## Requirements

### Requirement: One Set per ordered list of Tunes
An authenticated Account SHALL create a Set with `POST /api/sets` giving `tuneIds`, an ordered list of one to twenty existing Tune ids
(a Tune may repeat). There SHALL be one Set per distinct ordered list: an existing Set is returned with 200 OK, whoever created it, and
a new one with 201 Created. Two simultaneous identical requests SHALL end with one Set.

#### Scenario: Create a Set
- **GIVEN** alice is authenticated and the Tunes "Cooley's" and "The Kesh" exist
- **WHEN** alice sends `POST /api/sets` with those Tune ids in that order
- **THEN** the response status is 201 Created
- **AND** the Set lists "Cooley's" then "The Kesh"

#### Scenario: The same list gives the same Set
- **GIVEN** alice created the Set of "Cooley's" then "The Kesh"
- **WHEN** bob sends `POST /api/sets` with the same Tune ids in the same order
- **THEN** the response status is 200 OK
- **AND** the Set has the same id, and only one Set exists

#### Scenario: Another order is another Set
- **GIVEN** the Set of "Cooley's" then "The Kesh" exists
- **WHEN** alice creates the Set of "The Kesh" then "Cooley's"
- **THEN** the response status is 201 Created
- **AND** two Sets exist

#### Scenario: A Set of one Tune
- **WHEN** alice creates a Set from the single Tune "Cooley's"
- **THEN** the response status is 201 Created

### Requirement: Invalid Set requests
An empty list, more than twenty Tunes or an unknown Tune id SHALL answer 400 Bad Request and create nothing. An unauthenticated
`POST /api/sets` SHALL answer 401 Unauthorized.

#### Scenario: Invalid lists
- **WHEN** alice sends an empty list, or a list with an unknown Tune id
- **THEN** the response status is 400 Bad Request
- **AND** no Set is created

#### Scenario: Anonymous request
- **WHEN** an unauthenticated client sends `POST /api/sets`
- **THEN** the response status is 401 Unauthorized

### Requirement: Browse Sets
The system SHALL list Sets with `GET /api/sets` as pages and return one with `GET /api/sets/{id}` (404 when it does not exist). A page is
`{ items, nextCursor }`: `limit` (default 50, at most 100) sets the page size, `after` takes the `nextCursor` of the previous page, and
`nextCursor` is null on the last page. A `limit` outside 1..100 or an `after` that is not a cursor the system issued is answered with 400.
A Set carries its id and its Tunes in order, each with id, name and Dance type. The list is ordered by creation time, then id, optionally
filtered by `tuneId` to the Sets that contain that Tune. Reading is open to anonymous visitors, like Tunes.

#### Scenario: List the Sets of a Tune
- **GIVEN** the Sets (Cooley's, The Kesh) and (The Kesh)
- **WHEN** a client sends `GET /api/sets?tuneId=<Cooley's id>`
- **THEN** `items` holds only the first Set and `nextCursor` is null

#### Scenario: First page
- **GIVEN** 120 Sets
- **WHEN** a client sends `GET /api/sets`
- **THEN** `items` holds 50 Sets and `nextCursor` is not null

#### Scenario: Following the cursor
- **GIVEN** 120 Sets
- **WHEN** a client follows `nextCursor` until it is null
- **THEN** every Set is returned exactly once over 3 pages

#### Scenario: Bad paging parameters
- **WHEN** a client sends `GET /api/sets?limit=0` or `GET /api/sets?after=garbage`
- **THEN** the response status is 400 Bad Request

#### Scenario: Unknown Set
- **WHEN** a client sends `GET /api/sets/unknown`
- **THEN** the response status is 404 Not Found

### Requirement: Sets in the UI
The UI SHALL offer a Sets page listing Sets with their Tunes in order, each Tune linking to its Tune page, a Set page listing its Tunes in order with links to the Tune pages,
and a builder where an authenticated Account searches Tunes, adds them to the list, moves them up or down with buttons, removes them, and
creates the Set. When the Set already existed the UI SHALL go to it and say so. The builder SHALL be operable with the keyboard, announce
list changes to assistive technology, and use the theme tokens.

#### Scenario: Build a Set
- **GIVEN** alice is on the builder
- **WHEN** she adds "The Kesh" then "Cooley's", moves "Cooley's" up, and creates the Set
- **THEN** she lands on the page of the Set listing "Cooley's" then "The Kesh"

#### Scenario: The Set already existed
- **GIVEN** the Set alice builds exists already
- **WHEN** she creates it
- **THEN** she lands on that Set's page and a message says it already existed

#### Scenario: Follow a Tune from the Sets page
- **GIVEN** the Sets page lists the Set (Cooley's, The Kesh)
- **WHEN** a visitor follows the "The Kesh" link
- **THEN** the browser goes to the page of that Tune

### Requirement: Sets page loads a page at a time
The Sets page SHALL load its list a page at a time: it loads the next page when the end of the list scrolls into view and always offers a
*Load more* button while more pages exist. A live update of Sets reloads the pages already loaded and keeps the scroll position.

#### Scenario: Load more
- **GIVEN** more Sets than one page
- **WHEN** a visitor activates *Load more*
- **THEN** the next Sets are appended and the button disappears after the last page

#### Scenario: Live update keeps the position
- **GIVEN** a visitor scrolled through 3 pages
- **WHEN** a live event announces a change to Sets
- **THEN** the loaded Sets refresh and the scroll position is unchanged

### Requirement: Sets are listed as rows
The Sets page SHALL list Sets as rows with a play button, the Tunes in order (their names as links, in Compact on one line), their Dance types and the number of Tracks where the Set is heard, with the same List / Compact switch as the Tracks page. The play button SHALL play the Reference transcriptions of the Set's Tunes one after the other, skipping a Tune that has none.

#### Scenario: Play a Set
- **GIVEN** the Set of "Cooley's" then "The Kesh", both with a Reference transcription
- **WHEN** a visitor activates its play button
- **THEN** "Cooley's" plays and "The Kesh" follows

#### Scenario: A Tune without transcription
- **GIVEN** the second Tune of a Set has no Reference transcription
- **WHEN** the Set is played
- **THEN** the first Tune plays and the second is skipped

#### Scenario: Compact
- **GIVEN** the Compact view
- **THEN** each Set is one line listing its Tunes' names

#### Scenario: Tracks where it is heard
- **GIVEN** a Set recorded by two Tracks and another recorded by none
- **WHEN** the Sets page lists them
- **THEN** one call to `GET /api/sets/track-counts?id=...&id=...` gives their numbers of Tracks, with no call per row
- **THEN** the rows show 2 and 0
