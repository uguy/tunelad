## MODIFIED Requirements

### Requirement: Sources answer in a fixed order
The system SHALL ask sources in the configured order: declared data (`declared-bands`), declared Albums, then thesession.org. The first source that answers for a value wins and values from different sources SHALL NOT be merged.

#### Scenario: A declared Album wins over thesession.org
- **GIVEN** an Album with the Track's Artist and title exists
- **WHEN** the Track is enriched
- **THEN** the Track is put on that Album and thesession.org is not asked for an Album

#### Scenario: A declared Band wins over an external source
- **GIVEN** a declared Band "The Bothy Band" with members, and an external source that also lists members for "Bothy Band"
- **WHEN** a Track by the unclassified Artist "Bothy Band" is enriched
- **THEN** the members are those of the declared Band and the external source is not asked

## ADDED Requirements

### Requirement: Bands are discovered from declared Bands first
The system SHALL, for an Artist that is unclassified or a Band without members, look for a declared Band of the same name ignoring case, surrounding whitespace, punctuation and a leading "The". When one has members, the Artist SHALL become a Band whose members are Musicians of those names, with `declared-bands` as the Provenance source of the kind and members found. Other sources are asked only when no declared Band answers.

#### Scenario: Same Band under another spelling
- **GIVEN** a Band "The Bothy Band" declared by an Account with members "Matt Molloy" and "Paddy Keenan"
- **WHEN** a Track by the unclassified Artist "bothy band" is enriched
- **THEN** that Artist is a Band whose members are Matt Molloy and Paddy Keenan, found by `declared-bands`

#### Scenario: Declared Band without members
- **GIVEN** a declared Band "Dervish" with no members and no other source knowing them
- **WHEN** a Track by Artist "Dervish" is enriched
- **THEN** no member is stored and the Artist keeps its kind

#### Scenario: A declared kind or member list is kept
- **GIVEN** an Artist an Account declared a Musician, or a Band whose members an Account set
- **WHEN** a Track by it is enriched and a source finds another kind or members
- **THEN** the Artist keeps its declared kind and members

#### Scenario: Already complete Artist is not asked again
- **GIVEN** a Band that has members
- **WHEN** a Track by it is enriched
- **THEN** no source is asked about the Artist

#### Scenario: A member that is a Band is skipped
- **GIVEN** a source that lists a Band, or the Band itself, among a Band's members
- **WHEN** the Band is classified
- **THEN** that member is not stored
