# Spec Delta

## MODIFIED Requirements

### Requirement: List tracks
The system SHALL list Tracks with `GET /api/tracks` as pages, newest first (by creation time, then id). A page is
`{ items, nextCursor }`: `limit` (default 50, at most 100) sets the page size, `after` takes the `nextCursor` of the
previous page, and `nextCursor` is null on the last page. A `limit` outside 1..100 or an `after` that is not a cursor
the system issued is answered with 400. Each item has its `id`, `title`, `description`, `artist`, `album`, `format`
and `owner`.

#### Scenario: Library with tracks
- **GIVEN** two tracks have been uploaded
- **WHEN** a client requests `GET /api/tracks`
- **THEN** `items` contains both tracks with their metadata and owner, and `nextCursor` is null

#### Scenario: Empty library
- **GIVEN** no track has been uploaded
- **WHEN** a client requests `GET /api/tracks`
- **THEN** `items` is empty and `nextCursor` is null

#### Scenario: First page
- **GIVEN** 120 Tracks
- **WHEN** a client sends `GET /api/tracks`
- **THEN** `items` holds the 50 newest Tracks and `nextCursor` is not null

#### Scenario: Following the cursor
- **GIVEN** 120 Tracks
- **WHEN** a client follows `nextCursor` until it is null
- **THEN** every Track is returned exactly once, newest first, over 3 pages

#### Scenario: Tracks created in the same instant
- **GIVEN** 3 Tracks with the same creation time and a page size of 2
- **WHEN** a client follows the cursor across the page boundary
- **THEN** none is skipped or repeated

#### Scenario: A Track added between two pages
- **GIVEN** a client has the first page
- **WHEN** a Track is uploaded and the client requests the next page
- **THEN** no Track of the first page is repeated

#### Scenario: Invalid paging parameters
- **WHEN** a client sends `GET /api/tracks?limit=0`, `?limit=101` or `?after=garbage`
- **THEN** the response status is 400 Bad Request

## ADDED Requirements

### Requirement: Tracks page loads a page at a time
The Tracks page SHALL load its list a page at a time: it loads the next page when the end of the list scrolls into
view and always offers a *Load more* button while more pages exist. A live update of Tracks reloads the pages already
loaded and keeps the scroll position.

#### Scenario: Load more
- **GIVEN** more Tracks than one page
- **WHEN** a visitor activates *Load more*
- **THEN** the next Tracks are appended and the button disappears after the last page

#### Scenario: Live update keeps the position
- **GIVEN** a visitor scrolled through 3 pages
- **WHEN** a live event announces a change to Tracks
- **THEN** the loaded Tracks refresh and the scroll position is unchanged
