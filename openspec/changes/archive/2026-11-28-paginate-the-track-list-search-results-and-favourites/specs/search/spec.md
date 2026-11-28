# Spec Delta

## MODIFIED Requirements

### Requirement: Search tracks by words in title or description
The system SHALL return, on `GET /api/tracks/search?q=<text>`, a page `{ items, nextCursor }` of the tracks whose title
or description contains at least one of the words in the query, with the same item fields as the track list. Matching
SHALL be case-insensitive. `limit` (default 50, at most 100) and `after` (the `nextCursor` of the previous page) work
as for the track list. A ranked page is addressed by offset behind the opaque cursor. A bad `limit` or `after` is
answered with 400.

#### Scenario: Match on a title word
- **GIVEN** tracks titled "Knees Up" and "Mossy Banks" have been uploaded
- **WHEN** a client searches for `knees`
- **THEN** `items` contains "Knees Up" and not "Mossy Banks"

#### Scenario: Match on a description word
- **GIVEN** a track whose description mentions "Breabach" and another whose description does not
- **WHEN** a client searches for `breabach`
- **THEN** `items` contains only the track whose description mentions "Breabach"

#### Scenario: Case-insensitive match
- **GIVEN** a track titled "Knees Up" has been uploaded
- **WHEN** a client searches for `KNEES`
- **THEN** `items` contains "Knees Up"

#### Scenario: Any query word matches
- **GIVEN** tracks titled "Knees Up" and "Mossy Banks" have been uploaded
- **WHEN** a client searches for `knees mossy`
- **THEN** `items` contains both tracks

#### Scenario: Ranked results over several pages
- **GIVEN** 120 Tracks matching `reel`
- **WHEN** a client follows `nextCursor` until it is null
- **THEN** every match is returned once, best first, over 3 pages

#### Scenario: Invalid paging parameters
- **WHEN** a client sends `GET /api/tracks/search?q=reel&limit=0` or `&after=garbage`
- **THEN** the response status is 400 Bad Request

### Requirement: Blank query returns every track
The system SHALL return all stored tracks, as pages newest first like `GET /api/tracks`, when the search query is
empty or contains only whitespace.

#### Scenario: Empty query
- **GIVEN** two tracks have been uploaded
- **WHEN** a client requests `GET /api/tracks/search?q=`
- **THEN** `items` contains both tracks

#### Scenario: Whitespace-only query
- **GIVEN** two tracks have been uploaded
- **WHEN** a client searches for a query made only of spaces
- **THEN** `items` contains both tracks

#### Scenario: Blank query over several pages
- **GIVEN** 120 Tracks
- **WHEN** a client sends `GET /api/tracks/search?q=` and follows the cursor
- **THEN** it receives every Track once, newest first

### Requirement: No match returns an empty result
The system SHALL return a page with no items and a null `nextCursor` when no track matches the query.

#### Scenario: Unmatched word
- **GIVEN** tracks have been uploaded
- **WHEN** a client searches for a word that appears in no title or description
- **THEN** `items` is empty and `nextCursor` is null

## ADDED Requirements

### Requirement: Search results load a page at a time
The search results on the Tracks page SHALL load a page at a time with infinite scroll and a *Load more* button while
more pages exist. Changing the query starts again from the first page.

#### Scenario: New query restarts
- **GIVEN** a visitor loaded 3 pages of results
- **WHEN** they change the query
- **THEN** the results start again from the first page
