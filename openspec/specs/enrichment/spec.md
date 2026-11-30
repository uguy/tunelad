# enrichment Specification

## Purpose
Fills in what a Track lacks (Album, cover, release date, Artist kind, Band members, Tunes) from ordered sources in the background, keeping the Provenance of every found value.

## Requirements

### Requirement: Enrichment runs in the background
The system SHALL enrich a Track after it is saved, without delaying or failing its upload. A source that is unreachable or slow SHALL be skipped; the Track keeps what is already known and nothing is retried automatically.

#### Scenario: Upload does not wait
- **WHEN** an Account uploads a Track while thesession.org is unreachable
- **THEN** the upload succeeds with the same response as without enrichment
- **AND** the Track keeps its tag-derived values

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

### Requirement: Found Albums are stored
The system SHALL store a new Album when the tags or a source give an Album title and no Album with the same Artist and title (ignoring case and surrounding whitespace) exists, and fill it with every detail found; missing details stay empty. A Session recording SHALL NOT be given an Album.

#### Scenario: New Album from tags alone
- **GIVEN** a Track tagged with Artist "Dervish" and album "Live in Palma", and no such Album
- **WHEN** the Track is enriched
- **THEN** an Album "Live in Palma" by Dervish exists and holds the Track

#### Scenario: Same Album ignoring case
- **GIVEN** an Album "Live in Palma" by Dervish
- **WHEN** a Track tagged "  live in palma " by "dervish" is enriched
- **THEN** no second Album is created

#### Scenario: Session recording
- **GIVEN** a Track declared a Session recording
- **WHEN** it is enriched
- **THEN** no Album is searched or created for it

#### Scenario: thesession.org knows the recording but gives no details
- **GIVEN** thesession.org lists the Album (it exposes no cover, no release date, no Artist kind and no members)
- **WHEN** a Track of that Album is enriched
- **THEN** the Album's cover and release date stay empty and no value is stored with `thesession` as its source

### Requirement: Found Artists, Bands and Tunes are stored
The system SHALL store an Artist named in the tags when none matches, store a found classification and Band members (as Musicians) when the Artist is unclassified or a Band without members, and store a Tune found by a source when the catalogue lacks it.

#### Scenario: Band members found
- **GIVEN** an unclassified Artist and a source that lists its members
- **WHEN** a Track of that Artist is enriched
- **THEN** the Artist is a Band whose members are the listed Musicians

### Requirement: Found values never replace declared ones
Every stored found value SHALL record its Provenance. A found value SHALL fill an empty value only; an Account's edit SHALL always win over a later import, so a re-run is safe.

#### Scenario: Declared cover is kept
- **GIVEN** an Album whose cover was set by an Account
- **WHEN** enrichment finds another cover for it
- **THEN** the Album keeps the declared cover

### Requirement: Covers are copied, not hotlinked
The system SHALL download a found cover and serve it from the app; the Album SHALL NOT reference the source's URL.

#### Scenario: Cover copied
- **WHEN** a source gives a cover URL for an Album with no cover
- **THEN** the Album's cover URL points to the app and its image bytes equal the source's

#### Scenario: Cover not copied
- **WHEN** a source's cover is larger than the limit, is not a JPEG, PNG, WebP or GIF image, is slow, or is at (or redirects to) a private address
- **THEN** no cover is stored and the Album keeps no cover, with no error for the Track

#### Scenario: Declared cover is not downloaded over
- **GIVEN** an Album whose cover was declared
- **WHEN** a source finds a cover for it
- **THEN** the declared cover is kept and the source's image is not stored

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
