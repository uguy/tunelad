# Spec Delta

## MODIFIED Requirements

### Requirement: List my favourite tracks
The system SHALL return, on `GET /api/me/favourites`, a page `{ items, nextCursor }` of the authenticated user's
favourite tracks, with the same item fields as the track list, most recently marked first. `limit` (default 50, at
most 100) and `after` work as for the track list; a bad value is answered with 400. Tracks that no longer exist are
left out. It SHALL answer 401 Unauthorized, without redirecting, when the request is not authenticated.

#### Scenario: Most recent first
- **GIVEN** alice marked "Knees Up" and then "Mossy Banks" as favourites
- **WHEN** alice requests `GET /api/me/favourites`
- **THEN** `items` lists "Mossy Banks" before "Knees Up"

#### Scenario: No favourites
- **GIVEN** bob has marked no favourite
- **WHEN** bob requests `GET /api/me/favourites`
- **THEN** the response status is 200 OK, `items` is empty and `nextCursor` is null

#### Scenario: Anonymous request
- **WHEN** a client without a session or token requests `GET /api/me/favourites`
- **THEN** the response status is 401 Unauthorized and the response is not a redirect

#### Scenario: Pages in marking order
- **GIVEN** an Account with 120 favourites
- **WHEN** it follows `nextCursor` until it is null
- **THEN** it receives every favourite once, most recently marked first, over 3 pages

#### Scenario: Marked in the same instant
- **GIVEN** favourites marked at the same time and a page size of 1
- **WHEN** the client follows the cursor
- **THEN** none is skipped or repeated

#### Scenario: Invalid paging parameters
- **WHEN** a client sends `GET /api/me/favourites?limit=101` or `?after=garbage`
- **THEN** the response status is 400 Bad Request

### Requirement: Favourites page
The UI SHALL show the user's favourite tracks on `/tracks/favourites`, in the same track list as the Tracks page, so
they can be played, a page at a time with infinite scroll and a *Load more* button while more pages exist, and SHALL
show an empty state that points to the Tracks page when there are none. For an anonymous visitor the page SHALL offer
a link to log in instead of a list. Hearts across the app SHALL show the right state for every favourite, whether or
not its page is loaded.

#### Scenario: Favourites listed
- **GIVEN** `GET /api/me/favourites` returns "Knees Up" and "Mossy Banks" in `items`
- **WHEN** the user opens `/tracks/favourites`
- **THEN** both tracks are listed and can be played

#### Scenario: Empty state
- **GIVEN** `GET /api/me/favourites` returns no items
- **WHEN** the user opens `/tracks/favourites`
- **THEN** the page says there are no favourites yet and links to `/tracks`

#### Scenario: Anonymous visitor
- **GIVEN** `GET /api/me` responds 401 Unauthorized
- **WHEN** a visitor opens `/tracks/favourites`
- **THEN** the page offers a "Log in" link instead of a track list

#### Scenario: Load more
- **GIVEN** more favourites than one page
- **WHEN** the user activates *Load more*
- **THEN** the next favourites are appended

#### Scenario: Heart on an unloaded favourite
- **GIVEN** 120 favourites and a Tracks page showing a favourite beyond the first page of favourites
- **THEN** that track's heart shows as marked

## ADDED Requirements

### Requirement: List my favourite ids
The system SHALL return, on `GET /api/me/favourites/ids`, the ids of every track the authenticated user marked, as a
JSON array, so a client can show which tracks are favourites without loading them. It SHALL answer 401 Unauthorized
when the request is not authenticated.

#### Scenario: Ids of all favourites
- **GIVEN** an Account with 120 favourites
- **WHEN** it requests `GET /api/me/favourites/ids`
- **THEN** the array holds the 120 track ids

#### Scenario: Anonymous ids request
- **WHEN** a client without a session or token requests `GET /api/me/favourites/ids`
- **THEN** the response status is 401 Unauthorized
