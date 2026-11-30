## MODIFIED Requirements

### Requirement: Import Albums from thesession.org recordings
The system SHALL let an Administrator start an import with `POST /api/albums/import-dump`, which downloads `json/recordings.json`
from adactio/TheSession-data at run time and answers 202 Accepted. For each recording it SHALL create the Album (matched by
Artist and title ignoring case) with one Catalogue Track per track, and one Performance per listed tune in order. The Artist
SHALL be found or created unclassified. A tune whose thesession.org id is in the Tune catalogue SHALL resolve to that Tune;
otherwise the Performance SHALL be unresolved and keep the listed name. A Track SHALL get a Set only when all its
Performances resolve. A rerun SHALL add only what is missing and leave existing Albums and Tracks unchanged. A
non-Administrator gets 403, an unauthenticated request 401, and a request while an import runs 409. `GET
/api/albums/import-dump` SHALL return the state (`idle`, `running`, `done`, `failed`), the counts of Albums and Tracks
created and rows skipped, and the reason when failed.

#### Scenario: Import a recording whose Tunes are all known
- **GIVEN** the dump lists Dervish's "At the End of the Day" with a track of tunes 27 and 28, both in the catalogue
- **WHEN** an Administrator starts the import and it finishes
- **THEN** the Album exists by Dervish, an unclassified Artist, with one Catalogue Track whose two Performances are resolved and whose Set holds those Tunes

#### Scenario: An unknown Tune leaves the Track without a Set
- **GIVEN** a track lists tune 27 and a tune 999999 that is not in the catalogue
- **WHEN** the import finishes
- **THEN** the Catalogue Track has two Performances, the second unresolved with its listed name, and no Set

#### Scenario: Run again
- **GIVEN** an import has finished
- **WHEN** an Administrator starts it again
- **THEN** no Album or Track is created twice

#### Scenario: Not an Administrator
- **WHEN** alice, who is not an Administrator, sends `POST /api/albums/import-dump`
- **THEN** the response status is 403 Forbidden

#### Scenario: Download fails
- **GIVEN** the dump cannot be downloaded
- **WHEN** an Administrator starts the import
- **THEN** the state becomes `failed` with a reason and the Albums already created are kept
