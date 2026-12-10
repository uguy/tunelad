# explore/dashboards Specification

## Purpose
Let an Account explore read-only statistics about the catalogue as Dashboards: OpenUI Lang programs whose figures the browser fetches from bounded, Account-scoped queries.

## Requirements

### Requirement: Explore is opt-in
The system SHALL expose the `/api/explore` resources and the `/explore` page only when the feature is enabled by configuration. When it is disabled, `/api/explore/**` SHALL answer 404 to an authenticated Account and the UI SHALL show no link to it. It SHALL be disabled by default.

#### Scenario: Disabled by default
- **GIVEN** the application started without enabling Explore
- **WHEN** an authenticated Account requests `GET /api/explore/dashboards`
- **THEN** the answer is 404 and the page header has no Explore link

#### Scenario: Enabled
- **GIVEN** Explore is enabled
- **WHEN** an authenticated Account requests `GET /api/explore/dashboards`
- **THEN** the answer is 200 with the list of Dashboards

### Requirement: List the Dashboards
The system SHALL return, on `GET /api/explore/dashboards`, the Dashboards as `{ id, title, description }`, in a stable order. The request SHALL require an authenticated Account.

#### Scenario: Listing
- **GIVEN** Explore is enabled
- **WHEN** an Account lists the Dashboards
- **THEN** each of Dance type distribution, most played Tunes, Tunes most often played together, Artists by Track count, Tracks added over time and keys distribution is listed once

#### Scenario: Anonymous request
- **WHEN** a client with no session requests `GET /api/explore/dashboards`
- **THEN** the answer is 401

### Requirement: Read a Dashboard
The system SHALL return, on `GET /api/explore/dashboards/{id}`, `{ id, title, description, program }`, where `program` is the Dashboard's OpenUI Lang program: text written in the fixed component library whose figures are fetched from the queries by `Query` calls, not typed in the program. An unknown id SHALL be answered with 404.

#### Scenario: Read a Dashboard
- **WHEN** an Account reads the Dance type distribution Dashboard
- **THEN** the answer carries a program that parses against the component library and fetches its figures from the `dance_types` query

#### Scenario: Unknown Dashboard
- **WHEN** an Account reads `/api/explore/dashboards/nope`
- **THEN** the answer is 404

### Requirement: Run a query
The system SHALL return, on `GET /api/explore/queries/{name}` with the query's arguments as query parameters, a JSON array of rows, each row an object of the query's named columns. The queries are Dance type counts (`dance_types`), most played Tunes (`top_tunes`), Tunes played one right after the other in a Set (`tune_pairs`), Artists by Track count (`top_artists`), Tracks added per month (`tracks_over_time`) and keys (`keys`).

#### Scenario: Dance type distribution
- **GIVEN** the catalogue holds three jigs and one reel
- **WHEN** an Account runs `dance_types`
- **THEN** the rows list jig with 3 and reel with 1, and no other Dance type with a count above zero

#### Scenario: Tunes most often played together
- **GIVEN** two Sets both hold Tune A followed by Tune B, and a third holds Tune A followed by Tune C
- **WHEN** an Account runs `tune_pairs`
- **THEN** the pair A and B is listed with 2 Sets and the pair A and C with 1

### Requirement: Query answers are bounded and linked
The system SHALL give a ranked query answer at most 50 rows. A row that stands for a Tune, a Set or an Artist SHALL carry an `href` with the UI path to it, and the name shown SHALL be its current name.

#### Scenario: Long ranking
- **GIVEN** more than 50 Tunes appear in Sets
- **WHEN** an Account runs `top_tunes` with the largest limit it may ask
- **THEN** at most 50 rows are returned, most played first, each with an `href` to its Tune

### Requirement: Bad query requests are refused
The system SHALL answer a name that is not a query with 404, an unknown argument or a value outside its declared type, range or choices with 400, and a request with no session with 401.

#### Scenario: Invalid argument
- **WHEN** an Account runs `top_tunes?limit=1000` or `top_tunes?colour=red`
- **THEN** the answer is 400

#### Scenario: Unknown query or anonymous request
- **WHEN** an Account runs `/api/explore/queries/nope`, or a client with no session runs `dance_types`
- **THEN** the answers are 404 and 401

### Requirement: Queries are limited per Account
The system SHALL limit the queries an Account runs per period, answering 429 with a `Retry-After` header beyond the limit, so that a program, or a script, cannot hammer the database.

#### Scenario: Over the limit
- **GIVEN** an Account has used up its queries for the period
- **WHEN** it runs another
- **THEN** the answer is 429 with `Retry-After`

### Requirement: Figures come from the queries
The system SHALL show every figure of a Dashboard from the result of a query run when the Dashboard is displayed, so that the figures follow the catalogue while the program stays the same.

#### Scenario: Catalogue changes
- **GIVEN** a Dashboard is open
- **WHEN** a Set is created in another browser
- **THEN** the open Dashboard refreshes its figures, and the program it shows has not changed

### Requirement: Dashboards respect what an Account may see
The system SHALL compute queries only from data that every Account may see (Tunes, Sets, Tracks, Artists). No query SHALL expose Comments or another Account's private lists (Playlists, Favourites).

#### Scenario: Another Account's Favourites
- **GIVEN** Account A has marked Tracks as Favourites
- **WHEN** Account B runs any query or reads any Dashboard
- **THEN** nothing in the answer reveals or counts Account A's Favourites

### Requirement: Explore page
The UI SHALL provide an `/explore` page that lists the Dashboards and shows the selected one by rendering its program with theme tokens only. Every text from a program or from the catalogue SHALL be rendered as plain text.

#### Scenario: Open a Dashboard
- **GIVEN** Explore is enabled
- **WHEN** an Account opens `/explore` and selects Dance type distribution
- **THEN** its program is rendered with the figures fetched from the query

### Requirement: Charts and rows are accessible
The UI SHALL accompany every chart with the same figures as a table or text readable by assistive technology, and SHALL render every row that stands for a Tune, a Set or an Artist as a link to it.

#### Scenario: Chart and table
- **WHEN** an Account opens the Dance type distribution Dashboard
- **THEN** a chart and a table with the same counts are available, and a Tune row links to that Tune

### Requirement: Failures show a message
The UI SHALL show a short message, with a retry for a failed query, when a program cannot be parsed or a query fails, never a broken page.

#### Scenario: A query fails
- **GIVEN** a Dashboard is open and a query answers 429
- **WHEN** the figures cannot be fetched
- **THEN** a short message with a retry is shown in place of the failed figures

#### Scenario: Unparsable program
- **GIVEN** a program that the library's parser rejects
- **WHEN** the page renders it
- **THEN** a short message is shown and the rest of the page stays usable
