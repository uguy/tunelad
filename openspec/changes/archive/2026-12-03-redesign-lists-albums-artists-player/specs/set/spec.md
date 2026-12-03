# Spec Delta

## ADDED Requirements

### Requirement: Sets are listed as rows
The Sets page SHALL list Sets as rows with a play button, the Tunes in order (their names as links, in Compact on one line), their Dance types and the number of Tracks where the Set is heard, with the same List / Compact switch as the Tracks page. The play button SHALL play the Reference transcriptions of the Set's Tunes one after the other, skipping a Tune that has none.

#### Scenario: Play a Set
- **GIVEN** the Set of "Cooley's" then "The Kesh", both with a Reference transcription
- **WHEN** a visitor activates its play button
- **THEN** "Cooley's" plays and "The Kesh" follows

#### Scenario: A Tune without transcription
- **GIVEN** the second Tune of a Set has no Reference transcription
- **WHEN** the Set is played
- **THEN** the first Tune plays and the second is skipped

#### Scenario: Compact
- **GIVEN** the Compact view
- **THEN** each Set is one line listing its Tunes' names

#### Scenario: Tracks where it is heard
- **GIVEN** a Set recorded by two Tracks and another recorded by none
- **WHEN** the Sets page lists them
- **THEN** one call to `GET /api/sets/track-counts?id=...&id=...` gives their numbers of Tracks, with no call per row
- **THEN** the rows show 2 and 0
