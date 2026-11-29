## ADDED Requirements

### Requirement: List the Tracks of a Tune
The system SHALL answer `GET /api/tunes/{id}/tracks`, to anonymous clients too, with the Tracks that contain the Tune in a resolved Performance, as a page `{ items, nextCursor }` ordered by Track title (ignoring case, then id). Each item SHALL carry the Track's `id` and `title`, its Artist (`artist`, `artistId`, absent when none), its Album (`album`, `albumId`, absent when none), `startOffsetSeconds` of the Tune in the Track and `catalogue` (true for a Catalogue Track). A Track that contains the Tune more than once SHALL appear once, with the offset of its first Performance. `limit` (default 50, at most 100) sets the page size and `after` takes the `nextCursor` of the previous page; a `limit` outside 1..100 or an `after` the system did not issue SHALL answer 400. A Tune with no such Track, or an unknown Tune, SHALL answer 200 OK with an empty page.

#### Scenario: Tracks across the catalogue
- **GIVEN** two Tracks contain the Tune "The Kesh" in resolved Performances and a third does not
- **WHEN** a client requests `GET /api/tunes/{id}/tracks`
- **THEN** `items` holds the two Tracks with their title, Artist, Album and start offset

#### Scenario: A Catalogue Track
- **GIVEN** a Catalogue Track whose Performances are all resolved and include "The Kesh"
- **WHEN** a client requests the Tracks of "The Kesh"
- **THEN** the Catalogue Track is in `items` with `catalogue` true

#### Scenario: Unresolved Performances do not count
- **GIVEN** a Track with a Performance listed as "The Kesh" that belongs to no Tune
- **WHEN** a client requests the Tracks of the Tune "The Kesh"
- **THEN** that Track is not in `items`

#### Scenario: Same Tune twice in a Track
- **GIVEN** a Track holding "The Kesh" at positions 1 and 3
- **WHEN** a client requests the Tracks of "The Kesh"
- **THEN** the Track appears once, with the start offset of position 1

#### Scenario: Paging
- **GIVEN** 120 Tracks contain the Tune
- **WHEN** a client follows `nextCursor` with `limit=50` until it is null
- **THEN** every Track is returned exactly once over 3 pages

#### Scenario: Invalid paging parameters
- **WHEN** a client sends `?limit=0`, `?limit=101` or `?after=garbage`
- **THEN** the response status is 400 Bad Request

#### Scenario: Tune never recorded
- **WHEN** a client requests the Tracks of a Tune no Track contains
- **THEN** the response status is 200 OK and `items` is empty with a null `nextCursor`
