## ADDED Requirements

### Requirement: A Track's Tunes link to their Tune page
In a Track's details, the Tunes section SHALL link each resolved Performance to `/tunes/{id}` of its Tune. An unresolved Performance
SHALL stay plain text showing its listed name, with a muted "not in the catalogue" hint. The links SHALL be keyboard accessible and use
the theme tokens.

#### Scenario: A resolved Performance
- **GIVEN** the details of a Track show the Performance of "Cooley's", resolved to a Tune
- **WHEN** a visitor follows the "Cooley's" link
- **THEN** the browser goes to the page of that Tune

#### Scenario: An unresolved Performance
- **GIVEN** the details of a Track show a Performance listed as "The Mystery Reel" that belongs to no Tune
- **WHEN** the details are opened
- **THEN** "The Mystery Reel" is plain text, not a link, followed by a "not in the catalogue" hint
