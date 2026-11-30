## MODIFIED Requirements

### Requirement: Sources answer in a fixed order
The system SHALL ask sources in the configured order: declared data (`declared-bands`), declared Albums, then thesession.org, then Wikipedia. The first source that answers for a value wins and values from different sources SHALL NOT be merged.

#### Scenario: A declared Album wins over thesession.org
- **GIVEN** an Album with the Track's Artist and title exists
- **WHEN** the Track is enriched
- **THEN** the Track is put on that Album and thesession.org is not asked for an Album

#### Scenario: A declared Band wins over an external source
- **GIVEN** a declared Band "The Bothy Band" with members, and an external source that also lists members for "Bothy Band"
- **WHEN** a Track by the unclassified Artist "Bothy Band" is enriched
- **THEN** the members are those of the declared Band and the external source is not asked

#### Scenario: Wikipedia is asked after thesession.org
- **GIVEN** thesession.org knows nothing of an Album's cover and release date
- **WHEN** the Track is enriched
- **THEN** Wikipedia is asked for them, and its answer is stored with `wikipedia` as their Provenance source

## ADDED Requirements

### Requirement: Wikipedia is a Source for Artists, Bands and Albums
The system SHALL ask Wikipedia for an Artist that is unclassified or a Band without members, and for an Album's release date and cover when they are empty. From the Artist's article it SHALL find the kind (Band for a group, Musician for a solo performer) and the Band's members; from the Album's article its release date and cover. Wikipedia SHALL NOT be asked for a Tune's composer or ABC. A page that is not about an Artist or Album of that name, or an ambiguous one, SHALL count as unknown. Missing details stay empty.

#### Scenario: Band and members found
- **GIVEN** an unclassified Artist "Dervish" and no earlier source that knows it
- **WHEN** a Track by it is enriched and Wikipedia's article describes a group with members
- **THEN** the Artist is a Band whose members are those Musicians, found by `wikipedia`

#### Scenario: Solo performer
- **GIVEN** an unclassified Artist and a Wikipedia article about a solo performer
- **WHEN** a Track by it is enriched
- **THEN** the Artist is a Musician, found by `wikipedia`, and no member is stored

#### Scenario: Album release date and cover found
- **GIVEN** an Album with no release date and no cover, and a Wikipedia album article giving both
- **WHEN** a Track of that Album is enriched
- **THEN** the Album has that release date and a cover served by the app, both found by `wikipedia`

#### Scenario: Album article gives only a date
- **GIVEN** a Wikipedia album article with a release date and no cover
- **WHEN** a Track of that Album is enriched
- **THEN** the release date is stored and the cover stays empty

#### Scenario: Unknown or unrelated page
- **GIVEN** Wikipedia has no article of that name, a disambiguation page, or a page that is not about a musician or an album
- **WHEN** a Track is enriched
- **THEN** nothing is stored from Wikipedia and the Track keeps what it has

#### Scenario: Earlier source wins
- **GIVEN** an Artist or Album value found by `thesession` or declared by an Account
- **WHEN** Wikipedia has another value
- **THEN** the stored value is kept and no value is stored with `wikipedia` as its source

#### Scenario: No Tune details from Wikipedia
- **GIVEN** a Tune lacking its composer and ABC
- **WHEN** it is enriched
- **THEN** Wikipedia is not asked for them

#### Scenario: Wikipedia is down
- **GIVEN** Wikipedia is unreachable, slow or answers an error
- **WHEN** a Track is enriched
- **THEN** that Source is skipped, the upload and the other sources' findings are unaffected, and nothing is retried automatically
