# Spec Delta

## ADDED Requirements

### Requirement: Review queue of Tracks the import could not complete
The system SHALL accept the optional query parameter `review` on `GET /api/tracks`. With `review=true` the page SHALL hold only the Tracks to review, in the same order and with the same `limit`, `after` and `nextCursor` as the unfiltered list. A Track to review is a Track that is not a Session recording, is not a Catalogue Track, and has no Album or has no Set. The queue SHALL be derived at read time: it is never stored, so a Track leaves it as soon as it has an Album and a Set, or is declared a Session recording. With `review` absent or `false` the list SHALL be unchanged.

#### Scenario: A Track with no Album is to review
- **GIVEN** a Track with a Set and no Album, and a Track with a Set and an Album
- **WHEN** a client requests `GET /api/tracks?review=true`
- **THEN** the page holds only the first Track

#### Scenario: A Track with no Set is to review
- **GIVEN** a Track with an Album and no Set
- **WHEN** a client requests `GET /api/tracks?review=true`
- **THEN** the page holds that Track

#### Scenario: A Session recording is never to review
- **GIVEN** a Session recording with no Album and no Set
- **WHEN** a client requests `GET /api/tracks?review=true`
- **THEN** the page does not hold it

#### Scenario: A Catalogue Track is never to review
- **GIVEN** a Catalogue Track with no Set
- **WHEN** a client requests `GET /api/tracks?review=true`
- **THEN** the page does not hold it

#### Scenario: Completing a Track takes it out of the queue
- **GIVEN** a Track with no Album in the queue
- **WHEN** its owner edits it onto an Album
- **AND** it has a Set
- **THEN** `GET /api/tracks?review=true` no longer holds it

#### Scenario: Paging the queue
- **GIVEN** three Tracks to review and a `limit` of 2
- **WHEN** a client requests the first page, then the page after its `nextCursor`
- **THEN** the pages hold 2 then 1 Tracks, newest first, and the last `nextCursor` is null

#### Scenario: Without the parameter the list is unchanged
- **WHEN** a client requests `GET /api/tracks` or `GET /api/tracks?review=false`
- **THEN** every Track is listed as before

### Requirement: The Tracks page offers the review queue
The Tracks page SHALL offer a "To review" filter. Activating it SHALL list the Tracks to review, loaded from `GET /api/tracks?review=true`, and each entry SHALL say what is missing ("No album", "No set", or both). The filter SHALL be a toggle button with a pressed state, reachable by keyboard, and it SHALL show an empty-state message when the queue is empty. The queue SHALL be read again on live `track.indexed` and `track.unindexed` events. Deactivating the filter returns to the search results.

#### Scenario: Show the queue
- **GIVEN** the API answers one Track with no Album for `review=true`
- **WHEN** a visitor activates "To review" on the Tracks page
- **THEN** the page lists that Track with the hint "No album"

#### Scenario: Empty queue
- **GIVEN** the API answers an empty page for `review=true`
- **WHEN** a visitor activates "To review"
- **THEN** the page says no Track needs review

#### Scenario: Leave the queue
- **WHEN** the visitor deactivates "To review"
- **THEN** the page lists the search results again
