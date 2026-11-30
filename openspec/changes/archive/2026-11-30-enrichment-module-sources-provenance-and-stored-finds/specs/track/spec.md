# Spec Delta

## ADDED Requirements

### Requirement: A Track's Artist and Album title are stored as best effort
The system SHALL store whatever a Track names (declared at upload or in an edit, read from the file's tags, or hinted by its import directory): the Artist when it has a name, and, unless the Track is a Session recording, the Album when it has a title, matched on Artist and title ignoring case and surrounding whitespace and created when absent. A Track with a title and no Artist SHALL be put on an Album with no Artist. The Album's cover and release date stay empty until set or found.

#### Scenario: Declared Artist and album at upload
- **WHEN** an Account uploads a Track with Artist "Dervish" and album "Live in Palma"
- **THEN** that Artist and an Album "Live in Palma" by Dervish exist, and `GET /api/albums/{id}` lists the Track

#### Scenario: Album read from the tags
- **GIVEN** an uploaded Track whose tags name Artist "Dervish" and album "Live in Palma"
- **WHEN** the tags are applied
- **THEN** the Track is on that Album, and a second Track with the same tags joins it, creating no second Album

#### Scenario: Album with no Artist
- **WHEN** a Track has an album title "Live in Palma" and no Artist
- **THEN** an Album "Live in Palma" with no Artist exists and holds the Track

#### Scenario: Artist given later
- **GIVEN** a Track on the Artist-less Album "Live in Palma"
- **WHEN** an Account sets its Artist to "Dervish"
- **THEN** the Track is on the Album "Live in Palma" by Dervish

#### Scenario: Artist without album
- **WHEN** a Track has Artist "Dervish" and no album title
- **THEN** the Artist exists and no Album is created

#### Scenario: Album title changed in an edit
- **WHEN** an Account changes a Track's album title to "Harmony Hill"
- **THEN** the Track leaves its former Album and is on the Album "Harmony Hill" by its Artist

#### Scenario: Session recording
- **WHEN** a Track declared a Session recording has an album title
- **THEN** no Album is created for it

### Requirement: Provenance of Album and Artist values
The system SHALL record, for an Album's cover and release date, an Artist's kind and each Band member, whether it was declared by an Account or found by a named source, and SHALL expose it in the Album and Artist representations.

#### Scenario: Found cover is marked
- **WHEN** an Album's cover was found by thesession.org
- **THEN** `GET /api/albums/{id}` states that the cover was found, with its source

#### Scenario: Edit makes a value declared
- **GIVEN** an Album with a found release date
- **WHEN** an Account edits the release date
- **THEN** its Provenance becomes declared

### Requirement: Found values only fill empty ones
Commands from enrichment SHALL fill an Album's cover or release date, an Artist's kind and a Band's members only when the value is empty or itself found by a lower-priority source; they SHALL NOT change a declared value.

#### Scenario: Declared kind kept
- **GIVEN** an Artist an Account classified as Musician
- **WHEN** enrichment finds it to be a Band
- **THEN** the Artist remains a Musician

### Requirement: An Album is unique by Artist and title
The system SHALL refuse to create an Album by hand when one already exists with the same Artist (or none) and the same title, ignoring case and surrounding whitespace, with 409 Conflict.

#### Scenario: Duplicate Album
- **GIVEN** an Album "Live in Palma" by Dervish
- **WHEN** an Account creates an Album " live in palma " by "dervish"
- **THEN** the response is 409 Conflict and no second Album exists
