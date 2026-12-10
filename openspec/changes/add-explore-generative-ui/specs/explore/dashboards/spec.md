## ADDED Requirements

### Requirement: Explore is opt-in
The system SHALL expose the `/api/explore` resources and the `/explore` page only when the feature is enabled by configuration. When it is disabled, `/api/explore/**` SHALL answer 404 and the UI SHALL show no link to it. It SHALL be disabled by default.

#### Scenario: Disabled by default
- **GIVEN** the application started without enabling Explore
- **WHEN** an Account requests `GET /api/explore/dashboards`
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
The system SHALL return, on `GET /api/explore/dashboards/{id}`, the Dashboard's layout together with the data it shows, as one document: a tree of components from the fixed component library, whose figures are values computed by the system. An unknown id SHALL be answered with 404.

#### Scenario: Dance type distribution
- **GIVEN** the catalogue holds three jigs and one reel
- **WHEN** an Account reads the Dance type distribution Dashboard
- **THEN** the data lists jig with 3 and reel with 1, and no other Dance type with a count above zero

#### Scenario: Tunes most often played together
- **GIVEN** two Sets both hold Tune A followed by Tune B, and a third holds Tune A and Tune C
- **WHEN** an Account reads that Dashboard
- **THEN** the pair A and B is listed with 2 Sets and the pair A and C with 1

#### Scenario: Unknown Dashboard
- **WHEN** an Account reads `/api/explore/dashboards/nope`
- **THEN** the answer is 404

### Requirement: Figures are bounded and linked
The system SHALL cap every ranked list in a Dashboard at 50 rows. Each row that stands for a Tune, a Set or an Artist SHALL carry the id needed for the UI to link to it, and the name shown SHALL be the current name.

#### Scenario: Long ranking
- **GIVEN** more than 50 Tunes appear in Sets
- **WHEN** an Account reads the most played Tunes Dashboard
- **THEN** at most 50 rows are returned, most played first

### Requirement: Dashboards respect what an Account may see
The system SHALL compute Dashboards only from data that every Account may see (Tunes, Sets, Tracks, Artists, Repertoires). A figure about the calling Account's own Playlists or Favourites SHALL count only that Account's. No Dashboard SHALL expose Comments or another Account's private lists.

#### Scenario: Another Account's Favourites
- **GIVEN** Account A has marked Tracks as Favourites
- **WHEN** Account B reads any Dashboard
- **THEN** nothing in the answer reveals or counts Account A's Favourites

### Requirement: Explore page
The UI SHALL provide an `/explore` page that lists the Dashboards, shows the selected one, and renders each component with theme tokens only. Every chart SHALL be accompanied by the same figures as a table or text readable by assistive technology, and every row that stands for a Tune, a Set or an Artist SHALL be a link to it.

#### Scenario: Open a Dashboard
- **GIVEN** Explore is enabled
- **WHEN** an Account opens `/explore` and selects Dance type distribution
- **THEN** a chart and a table with the same counts are shown, and a Tune row links to that Tune

#### Scenario: Live refresh
- **GIVEN** a Dashboard is open
- **WHEN** a Set is created in another browser
- **THEN** the open Dashboard refreshes its figures
