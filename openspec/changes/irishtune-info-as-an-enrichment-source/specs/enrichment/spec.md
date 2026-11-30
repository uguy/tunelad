## MODIFIED Requirements

### Requirement: Sources answer in a fixed order
The system SHALL ask sources in the configured order: declared data (`declared-bands`), declared Albums, then thesession.org, then irishtune.info, then Wikipedia. The first source that answers for a value wins and values from different sources SHALL NOT be merged.

#### Scenario: A declared Album wins over thesession.org
- **GIVEN** an Album with the Track's Artist and title exists
- **WHEN** the Track is enriched
- **THEN** the Track is put on that Album and thesession.org is not asked for an Album

#### Scenario: A declared Band wins over an external source
- **GIVEN** a declared Band "The Bothy Band" with members, and an external source that also lists members for "Bothy Band"
- **WHEN** a Track by the unclassified Artist "Bothy Band" is enriched
- **THEN** the members are those of the declared Band and the external source is not asked

#### Scenario: irishtune.info is asked after thesession.org
- **GIVEN** thesession.org knows nothing of an Album's cover and release date, and irishtune.info knows both
- **WHEN** the Track is enriched
- **THEN** the Album has irishtune.info's cover and release date, with `irishtune` as their Provenance source, and Wikipedia is not asked for them

#### Scenario: Wikipedia is asked after thesession.org
- **GIVEN** neither thesession.org nor irishtune.info knows an Album's cover and release date
- **WHEN** the Track is enriched
- **THEN** Wikipedia is asked for them, and its answer is stored with `wikipedia` as their Provenance source

## ADDED Requirements

### Requirement: irishtune.info is a Source for Albums and Bands
The system SHALL ask irishtune.info for an Album's release date and cover when empty, and for an unclassified Artist or a Band without members. The Album is found by Artist and title (ignoring case, accents, punctuation, a leading "The"); none or several matches mean unknown. It gives the release year (as 1 January), the cover, and the Artist's latest album's musicians (members, only when several). Missing details stay empty; a Session recording's Album is not asked for.

#### Scenario: Album year, cover and Band members found
- **GIVEN** an Album "At the End of the Day" by the unclassified Artist "Dervish" with no release date and no cover, and an irishtune.info album page for it; the Artist's most recent album there lists six musicians
- **WHEN** a Track of that Album is enriched
- **THEN** the Album has release date 1 January 1996 and a cover served by the app, and Dervish is a Band with those Musicians, all found by `irishtune`

#### Scenario: Unknown or ambiguous Album
- **GIVEN** irishtune.info has no album, or two albums, for the Artist and title
- **WHEN** a Track is enriched
- **THEN** nothing is stored from irishtune.info and the Track keeps what it has

#### Scenario: Earlier source wins
- **GIVEN** an Artist or Album value declared by an Account or found by `thesession`
- **WHEN** irishtune.info has another value
- **THEN** the stored value is kept and no value is stored with `irishtune` as its source

#### Scenario: irishtune.info is down or its page is unreadable
- **GIVEN** irishtune.info is unreachable, slow, answers an error, or serves a page whose layout the system does not recognise
- **WHEN** a Track is enriched
- **THEN** that Source is skipped, the upload and the other sources' findings are unaffected, and nothing is retried automatically

### Requirement: irishtune.info is a Source for Tunes
The system SHALL ask irishtune.info for the Tunes of a Track's place on its Album when that place is known and a Performance is unresolved or a Tune lacks details. Each is matched to a catalogue Tune by title and Dance type (imported from thesession.org when missing); one with no single match is skipped alone. A matched Tune lacking a usual key is given irishtune.info's. Dance type, author and ABC are never taken from it.

#### Scenario: Tunes of a Track in set order
- **GIVEN** a Track at place 1 of that Album with no Tunes known, and irishtune.info lists Roscommon Reel, Eddie Duffy's Favourite and Touching Cloth for that place
- **WHEN** the Track is enriched
- **THEN** each of those Tunes that matches a catalogue Tune by title and Dance type is in the catalogue, in that order, without any Performance being linked

#### Scenario: A Tune without a single match is skipped
- **GIVEN** irishtune.info lists a Tune whose title and Dance type match no catalogue Tune and no thesession.org Tune, or several
- **WHEN** the Track is enriched
- **THEN** that Tune is not stored and the other Tunes of the place are

#### Scenario: Usual key filled
- **GIVEN** a matched Tune with no usual key and irishtune.info stating "E Dorian" for it
- **WHEN** the Track is enriched
- **THEN** the Tune's usual key is that key, and a Tune that already has one keeps it

#### Scenario: No composer or ABC from irishtune.info
- **GIVEN** a Tune lacking its composer and ABC
- **WHEN** it is enriched
- **THEN** irishtune.info is not asked for them
