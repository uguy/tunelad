# Spec Delta

## ADDED Requirements

### Requirement: List Albums as pages
`GET /api/albums` SHALL answer pages ordered by title, then id: `{ items, nextCursor }`, with `limit` (default 50, at most 100) and
`after` (the previous `nextCursor`), `nextCursor` null on the last page. A `limit` outside 1..100 or an `after` that is not a cursor the
system issued is answered with 400. Each item is an Album without its Tracks. Listing stays open without authentication.

#### Scenario: First page
- **GIVEN** 120 Albums
- **WHEN** a client sends `GET /api/albums`
- **THEN** `items` holds the first 50 Albums by title and `nextCursor` is not null

#### Scenario: Following the cursor
- **GIVEN** 120 Albums, some sharing a title
- **WHEN** a client follows `nextCursor` until it is null
- **THEN** every Album is returned exactly once, in title then id order

#### Scenario: Bad paging parameters
- **WHEN** a client sends `GET /api/albums?limit=101`
- **THEN** the response status is 400 Bad Request

### Requirement: Albums page loads a page at a time
The Albums page SHALL load its list, and its search results, a page at a time with infinite scroll and a *Load more* button while more
pages exist. Changing the query starts again from the first page. A live update of Albums reloads the pages already loaded and keeps the
scroll position.

#### Scenario: Load more
- **GIVEN** more Albums than one page
- **WHEN** a visitor activates *Load more*
- **THEN** the next Albums are appended and the button disappears after the last page

#### Scenario: New query restarts
- **GIVEN** a visitor loaded 3 pages of results
- **WHEN** they change the query
- **THEN** the results start again from the first page
