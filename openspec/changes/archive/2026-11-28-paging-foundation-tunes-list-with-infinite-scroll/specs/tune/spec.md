# Spec Delta

## MODIFIED Requirements

### Requirement: Browse Tunes
The system SHALL list Tunes with `GET /api/tunes` as pages, ordered by name (ignoring case, then id), optionally
filtered by `danceType` and by `q` (case-insensitive match on name or alias). A page is `{ items, nextCursor }`:
`limit` (default 50, at most 100) sets the page size, `after` takes the `nextCursor` of the previous page, and
`nextCursor` is null on the last page. A `limit` outside 1..100 or an `after` that is not a cursor the system issued
is answered with 400. The system SHALL return one Tune with `GET /api/tunes/{id}`, 404 if it does not exist. Tunes are
shared by all Accounts. Reading is open to anonymous visitors, like the library.

#### Scenario: Filter by Dance type
- **GIVEN** the Tunes "The Kesh" (jig) and "Cooley's" (reel)
- **WHEN** a client sends `GET /api/tunes?danceType=reel`
- **THEN** only "Cooley's" is in `items`

#### Scenario: Find by alias
- **GIVEN** "The Kesh" has the alias "Kesh Jig"
- **WHEN** a client sends `GET /api/tunes?q=kesh jig`
- **THEN** "The Kesh" is in `items`

#### Scenario: First page
- **GIVEN** 120 Tunes
- **WHEN** a client sends `GET /api/tunes` with no `limit`
- **THEN** `items` holds the first 50 Tunes by name and `nextCursor` is not null

#### Scenario: Following the cursor
- **GIVEN** 120 Tunes
- **WHEN** a client sends `GET /api/tunes?limit=50` then `GET /api/tunes?limit=50&after=<nextCursor>` until `nextCursor` is null
- **THEN** every Tune is returned exactly once, in name order, over 3 pages, the last holding 20

#### Scenario: Same name
- **GIVEN** 3 Tunes named "The Kesh" and a page size of 2
- **WHEN** a client follows the cursor across the page boundary
- **THEN** none of the 3 is skipped or repeated

#### Scenario: Last page
- **GIVEN** 50 Tunes
- **WHEN** a client sends `GET /api/tunes?limit=50`
- **THEN** `nextCursor` is null

#### Scenario: Paging a filtered list
- **GIVEN** 120 Tunes of which 60 are reels
- **WHEN** a client sends `GET /api/tunes?danceType=reel&limit=50` and follows the cursor
- **THEN** it receives the 60 reels over 2 pages and no other Tune

#### Scenario: Invalid paging parameters
- **WHEN** a client sends `GET /api/tunes?limit=0`, `?limit=101` or `?after=garbage`
- **THEN** the response status is 400 Bad Request

### Requirement: Tunes pages
The UI SHALL offer a Tunes page listing Tunes with a Dance type filter and a text filter, and a form to create a Tune or
import one by thesession.org id. The pages SHALL be keyboard accessible and use the theme tokens. The Tunes page SHALL
load the list a page at a time: it loads the next page when the end of the list scrolls into view, and always offers a
*Load more* button while more pages exist, so that keyboard and screen-reader users and browsers without scroll
observation can reach every Tune. Changing the search or the Dance type starts again from the first page. A live update
of Tunes refetches the pages already loaded and keeps the scroll position.

#### Scenario: Import from the UI
- **GIVEN** alice opens the Tunes page
- **WHEN** she enters thesession.org id 27 and submits
- **THEN** she lands on the detail page of "Cooley's"

#### Scenario: Scrolling loads the next page
- **GIVEN** more Tunes than one page
- **WHEN** the visitor scrolls to the end of the list
- **THEN** the next page is appended and the list keeps its place

#### Scenario: Load more
- **GIVEN** more Tunes than one page
- **WHEN** the visitor activates the *Load more* button with the keyboard
- **THEN** the next page is appended and the button disappears once the last page is loaded

#### Scenario: Filter restarts paging
- **GIVEN** three pages are loaded
- **WHEN** the visitor changes the Dance type
- **THEN** the list shows the first page of the filtered Tunes

#### Scenario: Live update keeps what is loaded
- **GIVEN** two pages are loaded and the visitor has scrolled down
- **WHEN** a Tune is created elsewhere
- **THEN** the two pages are refetched, the new Tune appears at its place, and the scroll position is unchanged

#### Scenario: Loading failure
- **WHEN** loading a further page fails
- **THEN** the loaded Tunes stay, an error is announced, and *Load more* retries
