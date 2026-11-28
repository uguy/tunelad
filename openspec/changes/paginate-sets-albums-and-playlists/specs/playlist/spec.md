# Spec Delta

## MODIFIED Requirements

### Requirement: Create and list my playlists
The system SHALL let an authenticated user create a playlist with `POST /api/playlists`, giving a `name` (required,
1 to 80 characters, not blank) and an optional `description`, and SHALL answer 201 Created with the playlist and its
`Location`. `GET /api/playlists` SHALL return the authenticated user's playlists as pages, most recently changed first
(then id): `{ items, nextCursor }`, with `limit` (default 50, at most 100) and `after` (the previous `nextCursor`),
`nextCursor` null on the last page; a `limit` outside 1..100 or an `after` that is not a cursor the system issued is
answered with 400. Each item has its `id`, `name`, `description`, `trackCount` and `updatedAt`. Playlists are private:
a user never sees or reaches another user's playlist, which answers 404 Not Found as if it did not exist. An
unauthenticated request SHALL answer 401 Unauthorized.

#### Scenario: Create a playlist
- **GIVEN** alice is authenticated
- **WHEN** alice posts `{"name": "Session tunes"}` to `/api/playlists`
- **THEN** the response status is 201 Created and the body has an `id`, the name "Session tunes" and `trackCount` 0

#### Scenario: Blank name
- **WHEN** alice posts `{"name": "  "}` to `/api/playlists`
- **THEN** the response status is 400 Bad Request and no playlist is created

#### Scenario: List my playlists
- **GIVEN** alice has the playlists "Session tunes" and "Slow airs", and bob has one
- **WHEN** alice requests `GET /api/playlists`
- **THEN** `items` contains alice's two playlists and not bob's, and `nextCursor` is null

#### Scenario: Following the cursor
- **GIVEN** alice has 120 playlists
- **WHEN** alice follows `nextCursor` until it is null
- **THEN** every playlist of hers is returned exactly once over 3 pages, most recently changed first

#### Scenario: Bad paging parameters
- **WHEN** alice requests `GET /api/playlists?after=garbage`
- **THEN** the response status is 400 Bad Request

#### Scenario: Someone else's playlist
- **GIVEN** bob owns a playlist
- **WHEN** alice requests `GET /api/playlists/{id}` with its id
- **THEN** the response status is 404 Not Found

#### Scenario: Anonymous request
- **WHEN** a client without a session or token requests `GET /api/playlists`
- **THEN** the response status is 401 Unauthorized

## ADDED Requirements

### Requirement: Playlists page loads a page at a time
The playlists list on `/tracks/playlists` SHALL load a page at a time with infinite scroll and a *Load more* button while more
pages exist; a live update of Playlists reloads the pages already loaded and keeps the scroll position. A playlist's own Tracks
stay on one page. The "Add to playlist" chooser SHALL list the playlists loaded so far and offer *Load more* while more pages exist.

#### Scenario: Load more
- **GIVEN** more playlists than one page
- **WHEN** the user activates *Load more*
- **THEN** the next playlists are appended and the button disappears after the last page

#### Scenario: Add to a playlist beyond the first page
- **GIVEN** the user has more playlists than one page
- **WHEN** they open "Add to playlist" and activate *Load more*
- **THEN** the next playlists appear and can be chosen
