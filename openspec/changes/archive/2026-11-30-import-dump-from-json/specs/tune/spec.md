## MODIFIED Requirements

### Requirement: Bulk import of thesession.org Tunes
The system SHALL let an Administrator start a bulk import with `POST /api/tunes/import-dump`, which downloads
`json/tunes.json` and `json/aliases.json` from adactio/TheSession-data at run time and answers 202 Accepted. For each thesession.org
tune id not yet in the catalogue it SHALL create a Tune from the first setting of that id only (name, Dance type, usual
key, Reference transcription), with the dump's aliases and its composer as author, and no popularity. A Tune already in
the catalogue SHALL be left unchanged. A row with an empty name or an unknown Dance type SHALL be skipped. A request
from a non-Administrator SHALL answer 403 Forbidden, an unauthenticated one 401, and a request while an import is
running 409 Conflict.

#### Scenario: Import the dump
- **GIVEN** the dump has tune 27 "Cooley's" (reel) with two settings and the alias "Cooley's Reel", composer "Unknown"
- **WHEN** an Administrator sends `POST /api/tunes/import-dump` and the import finishes
- **THEN** one Tune "Cooley's" exists, a reel, with the Reference transcription of the first setting
- **AND** it has the alias "Cooley's Reel"

#### Scenario: Run again
- **GIVEN** an import has finished
- **WHEN** an Administrator starts it again
- **THEN** no Tune is created twice and no existing Tune changes

#### Scenario: Resume after an interruption
- **GIVEN** a run stopped after creating part of the Tunes
- **WHEN** an Administrator starts it again
- **THEN** the missing Tunes are created and the existing ones are untouched

#### Scenario: Not an Administrator
- **WHEN** alice, who is not an Administrator, sends `POST /api/tunes/import-dump`
- **THEN** the response status is 403 Forbidden

#### Scenario: Skipped rows
- **GIVEN** the dump has a row with Dance type "foxtrot"
- **WHEN** the import finishes
- **THEN** no Tune is created for it and the run counts it as skipped
