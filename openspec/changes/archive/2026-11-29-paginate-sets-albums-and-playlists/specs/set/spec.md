# Spec Delta

## MODIFIED Requirements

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

## ADDED Requirements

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
