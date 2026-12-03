# Spec Delta

## ADDED Requirements

### Requirement: Tunes are listed as rows
The Tunes page SHALL list Tunes as rows with a play button, name, Dance type, usual key and number of Tracks where it is heard, with the same List / Compact switch as the Tracks page. The play button SHALL play the Tune's Reference transcription, and a Tune with none SHALL show it disabled. Playing one Tune SHALL stop any other sound of the app.

#### Scenario: Play a Reference transcription
- **GIVEN** the Tune "Cooley's" has a Reference transcription
- **WHEN** a visitor activates the play button of its row
- **THEN** the transcription plays

#### Scenario: No transcription
- **GIVEN** a Tune with no Reference transcription
- **THEN** the play button of its row is disabled

#### Scenario: One sound at a time
- **GIVEN** a Track is playing
- **WHEN** a visitor plays a Tune from the Tunes page
- **THEN** the Track pauses

#### Scenario: Tracks where it is heard
- **GIVEN** "The Kesh" is heard in three Tracks and "Cooley's" in none
- **WHEN** the Tunes page lists them
- **THEN** one call to `GET /api/tunes/track-counts?id=...&id=...` gives their numbers of Tracks, with no call per row
- **THEN** the row of "The Kesh" shows 3 and the row of "Cooley's" shows 0

### Requirement: Search the net for a Tune
The Tune page SHALL offer "Search the net" to an authenticated Account, calling `POST /api/tunes/{id}/enrich` and saying which details were filled and by which source; a detail that was found SHALL be marked with its source.

#### Scenario: Tune
- **GIVEN** alice is on the page of a Tune with no author
- **WHEN** she activates "Search the net" and an author is found
- **THEN** the page shows the author marked with its source

#### Scenario: Nothing found
- **WHEN** the answer fills nothing
- **THEN** the page says nothing was found

#### Scenario: Anonymous visitor
- **GIVEN** nobody is logged in
- **THEN** the page offers no "Search the net"
