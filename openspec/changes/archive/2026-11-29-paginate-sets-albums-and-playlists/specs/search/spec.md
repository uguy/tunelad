# Spec Delta

## ADDED Requirements

### Requirement: Album search returns pages
`GET /api/albums/search?q=` SHALL answer pages `{ items, nextCursor }` with `limit` (default 50, at most 100) and `after` (the previous
`nextCursor`). A non-blank query is ranked best match first and pages by offset behind the opaque cursor; a blank query lists every Album
by title then id, like `GET /api/albums`. A `limit` outside 1..100, or an `after` that is not a cursor the system issued for that kind of
listing, is answered with 400.

#### Scenario: Ranked pages
- **GIVEN** 120 Albums that match "dervish"
- **WHEN** a client follows `nextCursor` from `GET /api/albums/search?q=dervish` until it is null
- **THEN** every match is returned exactly once, best matches first, over 3 pages

#### Scenario: Blank query pages
- **GIVEN** 120 Albums
- **WHEN** a client sends `GET /api/albums/search?q=`
- **THEN** `items` holds the first 50 Albums by title and `nextCursor` is not null

#### Scenario: Wrong kind of cursor
- **WHEN** a client sends the cursor of a blank-query page with a non-blank query
- **THEN** the response status is 400 Bad Request
