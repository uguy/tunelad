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
The system SHALL ask sources in the configured order: declared data (`declared-bands`), declared Albums, then MusicBrainz, thesession.org, irishtune.info, then Wikipedia. MusicBrainz SHALL NOT be asked for a Tune's author, Reference transcription or key, which come from thesession.org and irishtune.info. The first source that answers for a value wins and values from different sources SHALL NOT be merged.

#### Scenario: A declared Album wins over thesession.org
- **GIVEN** an Album with the Track's Artist and title exists
- **WHEN** the Track is enriched
- **THEN** the Track is put on that Album and thesession.org is not asked for an Album

#### Scenario: A declared Band wins over an external source
- **GIVEN** a declared Band "The Bothy Band" with members, and an external source that also lists members for "Bothy Band"
- **WHEN** a Track by the unclassified Artist "Bothy Band" is enriched
- **THEN** the members are those of the declared Band and the external source is not asked

#### Scenario: irishtune.info is asked after thesession.org
- **GIVEN** MusicBrainz and thesession.org know nothing of an Album's cover and release date, and irishtune.info knows both
- **WHEN** the Track is enriched
- **THEN** the Album has irishtune.info's cover and release date, with `irishtune` as their Provenance source, and Wikipedia is not asked for them

#### Scenario: Wikipedia is asked after thesession.org
- **GIVEN** none of MusicBrainz, thesession.org and irishtune.info knows an Album's cover and release date
- **WHEN** the Track is enriched
- **THEN** Wikipedia is asked for them, and its answer is stored with `wikipedia` as their Provenance source

#### Scenario: MusicBrainz is asked first
- **GIVEN** MusicBrainz and irishtune.info both know an Album's release date
- **WHEN** the Track is enriched
- **THEN** the release date is MusicBrainz's, with `musicbrainz` as its Provenance source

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

### Requirement: Enrich an Album on request
An authenticated Account SHALL ask for an Album to be enriched with `POST /api/albums/{id}/enrich`, which searches the sources for its track list, the Tunes of each track, its release date and its cover, and answers 200 with a summary (`tracksFound`, `tracksAdded`, `tunesAdded`, `filled`, `sources`, `unreachable`) within the configured timeout. The Album needs an Artist and a title (else 409).

#### Scenario: Enrich an empty Album
- **GIVEN** the Album "At the End of the Day" by "Dervish" with no Tracks
- **WHEN** alice sends `POST /api/albums/{id}/enrich` and a source lists its tracks
- **THEN** the response is 200 with `tracksFound` equal to `tracksAdded`
- **AND** the Album lists those Tracks as Catalogue Tracks in order

#### Scenario: No Artist
- **GIVEN** an Album with no Artist
- **WHEN** alice sends the request
- **THEN** the response is 409 and no source is asked

#### Scenario: Nothing found
- **GIVEN** no source knows the Album
- **THEN** the response is 200 with every count 0 and the Album is unchanged

#### Scenario: A source is down
- **GIVEN** thesession.org is unreachable and irishtune.info answers
- **THEN** the response is 200, `unreachable` lists `thesession`, and irishtune.info's findings are applied

#### Scenario: Already running
- **GIVEN** a request for the Album is still running
- **WHEN** bob sends another for the same Album
- **THEN** the response is 409

#### Scenario: Unauthenticated
- **WHEN** a client without credentials sends the request
- **THEN** the response is 401

#### Scenario: Unknown Album
- **WHEN** alice sends the request for an Album that does not exist
- **THEN** the response is 404

### Requirement: A found track list becomes Catalogue Tracks
The Tracks found for an Album SHALL be added to it as Catalogue Tracks (no audio) at their positions. A found track whose title matches, ignoring case, punctuation and surrounding whitespace, a Track already on the Album, or whose position is already taken by a Track, SHALL NOT be added. Existing Tracks, with or without audio, SHALL NOT be changed in title or position. A Session recording SHALL NOT be given an Album's Tracks. Running again SHALL add only what is still missing.

#### Scenario: Missing tracks added
- **GIVEN** an Album with the audio Tracks 1 and 3 and a source listing five tracks
- **WHEN** it is enriched
- **THEN** Catalogue Tracks are added at positions 2, 4 and 5 and Tracks 1 and 3 are unchanged

#### Scenario: Same title at another position
- **GIVEN** an Album whose Track "Wassalou River" is at position 2 and a source listing it at position 3
- **WHEN** it is enriched
- **THEN** no Catalogue Track is added for it

#### Scenario: Run again
- **GIVEN** an Album was enriched
- **WHEN** it is enriched again
- **THEN** `tracksAdded` is 0 and no Track is created twice

#### Scenario: Audio attaches later
- **GIVEN** an enriched Album with the Catalogue Track "Five and Drive"
- **WHEN** an Account uploads audio titled "Five and Drive" by the same Artist
- **THEN** the upload is offered that Catalogue Track as its place, as for any Catalogue Track

### Requirement: The Tunes of a found track
The Tunes listed with a found track SHALL be stored as its Performances in order, each matched to the catalogue as the sources already do (by thesession.org id, or by title and Dance type), else unresolved with its listed name. The Track gets a Set only when every Performance resolves. A Catalogue Track already on the Album with no Performances SHALL get the Tunes the sources know for its place. A Track with audio, and a Catalogue Track that has Performances, SHALL NOT be changed.

#### Scenario: Tunes found
- **GIVEN** a source lists "Cooley's" and "The Kesh" for the first track of an Album, both in the catalogue
- **WHEN** the Album is enriched
- **THEN** its Catalogue Track has two resolved Performances and a Set of those Tunes

#### Scenario: Unknown Tune
- **GIVEN** the second listed Tune is not in the catalogue
- **THEN** the Catalogue Track has two Performances, the second unresolved with its listed name, and no Set

#### Scenario: A Catalogue Track already there
- **GIVEN** the Album has the Catalogue Track at place 2 with no Performances and a source lists two Tunes for place 2
- **WHEN** the Album is enriched
- **THEN** that Track gets the two Tunes as Performances and keeps its title

#### Scenario: A Track with audio is left alone
- **GIVEN** a Track with audio and no Performances on the Album
- **WHEN** the Album is enriched
- **THEN** its Performances are unchanged

### Requirement: Track lists come from the first source that has one
The track list of an Album (positions and titles) SHALL come from the first source in the configured order that has one: MusicBrainz, thesession.org, irishtune.info, then Wikipedia (titles only). Lists SHALL NOT be merged. A track's title SHALL be the source's, or, when it gives none, the names of its Tunes joined with " / ".

#### Scenario: thesession.org lists tracks and Tunes
- **GIVEN** MusicBrainz does not know the Album and thesession.org lists a track of the Tunes "Cooley's" and "The Kesh"
- **WHEN** the Album is enriched
- **THEN** a Catalogue Track titled "Cooley's / The Kesh" is added with those two Tunes as Performances, found by `thesession`

#### Scenario: irishtune.info when the others do not know it
- **GIVEN** neither MusicBrainz nor thesession.org knows the Album and irishtune.info's album page lists three tracks with their Tunes
- **THEN** three Catalogue Tracks are added with those Tunes, found by `irishtune`

#### Scenario: Wikipedia gives titles only
- **GIVEN** no other source knows the Album and Wikipedia's article lists seven tracks
- **THEN** seven Catalogue Tracks are added with the article's titles and no Performances, found by `wikipedia`

#### Scenario: Not the Album
- **GIVEN** a source's search finds no match, several, or a page that is not about that Album
- **THEN** that source counts as unknown for the list and nothing is stored from it

#### Scenario: Unrecognised layout
- **GIVEN** a track table or listing has a layout the source does not recognise
- **THEN** the source counts as unknown and nothing is stored from it

### Requirement: The Tunes of a list from another source
When the track list comes from a source that gives no Tunes, the Tunes of its tracks SHALL come from the first of thesession.org and irishtune.info whose list for the Album has the same number of tracks, matched by position. When the numbers differ, the tracks SHALL have no Performances rather than a guess.

#### Scenario: MusicBrainz gives the titles
- **GIVEN** MusicBrainz lists the Album with eleven tracks and thesession.org lists it with eleven tracks of Tunes
- **WHEN** the Album is enriched
- **THEN** eleven Catalogue Tracks are added with MusicBrainz's titles, and each gets the Tunes thesession.org lists for its place, found by `thesession`

#### Scenario: Different number of tracks
- **GIVEN** MusicBrainz lists twelve tracks and thesession.org lists eleven
- **THEN** the twelve Catalogue Tracks are added with no Performances

### Requirement: Release date and cover on request
A request to enrich an Album SHALL also fill its empty release date and cover from the sources, under the existing rules (the first source to answer wins, a declared value is kept, a cover is copied, not hotlinked).

#### Scenario: Date and cover filled
- **GIVEN** an Album with neither and a source that has both
- **WHEN** it is enriched
- **THEN** `filled` lists `releaseDate` and `cover`, each with its source as Provenance

#### Scenario: Declared values kept
- **GIVEN** an Album whose cover alice set
- **WHEN** it is enriched
- **THEN** the cover is unchanged and `filled` does not list it

### Requirement: irishtune.info gives the instruments of an Album's musicians
When an Album is enriched and irishtune.info's album page lists its musicians with their instruments, each musician that is the Album's Artist or a member of it SHALL get the instruments listed beside them when their own instruments are empty (matched by name, ignoring case and whitespace). Other musicians SHALL NOT be created or changed, and a declared instrument list SHALL be kept.

#### Scenario: Instruments filled
- **GIVEN** the Album's page lists "Michael McGoldrick (flute, uilleann pipes)", and he is its Artist with no instruments
- **WHEN** the Album is enriched
- **THEN** his instruments are flute and uilleann pipes, found by `irishtune`

#### Scenario: A musician that is not a member
- **GIVEN** the page lists a guest musician who is not a member of the Artist
- **THEN** no Artist is created for the guest

#### Scenario: Declared kept
- **GIVEN** his instruments were set by an Account
- **THEN** they are unchanged

### Requirement: MusicBrainz is a Source for Artists, Albums and track lists
The system SHALL ask MusicBrainz, in its place in the configured order, for everything but a Tune's author, Reference transcription and key. A search with no single exact match, or a page that is not about that Artist or Album, SHALL count as unknown, and an unreachable, slow or failing MusicBrainz SHALL be skipped.

#### Scenario: Several matches
- **GIVEN** MusicBrainz finds two Artists named "Dervish"
- **THEN** MusicBrainz counts as unknown for it and the later sources are asked

#### Scenario: No Tune details
- **GIVEN** a Tune lacking its author and Reference transcription
- **WHEN** it is enriched
- **THEN** MusicBrainz is not asked

#### Scenario: MusicBrainz is down
- **GIVEN** MusicBrainz is unreachable, slow or answers an error
- **THEN** it is skipped and the other sources are asked

### Requirement: MusicBrainz gives an Artist's details
For an Artist, MusicBrainz SHALL give the kind (person or group), origin (its area), active-since year, instruments, official website, the Band's members with the years of their membership, and the Wikipedia article it links.

#### Scenario: Artist found
- **GIVEN** an unclassified Artist "Altan" and MusicBrainz describing one group from Donegal, begun in 1987, with five members
- **WHEN** it is enriched
- **THEN** it is a Band with origin "Donegal" and active since 1987, each found by `musicbrainz`, with its five members

#### Scenario: Members with years
- **GIVEN** MusicBrainz lists a member from 2003 until 2008
- **THEN** the member is stored with those years

### Requirement: MusicBrainz gives an Album's details
For an Album, MusicBrainz SHALL give the release date, the track list (titles and positions) and the cover, which comes from the Cover Art Archive and is copied, not hotlinked.

#### Scenario: Album found
- **GIVEN** an Album with no release date, track list or cover and MusicBrainz holding all three
- **WHEN** it is enriched
- **THEN** it has the release date, the Catalogue Tracks and a cover served by the app, found by `musicbrainz`

### Requirement: MusicBrainz is asked politely
Requests to MusicBrainz SHALL carry a User-Agent with the application name, its version and the contact configured as `tunelad.enrichment.musicbrainz.contact` (by default the project's public repository URL), SHALL be at least one second apart across the whole application, never run in parallel, and never be retried. Only its public data SHALL be read; its annotations SHALL NOT be stored.

#### Scenario: User-Agent
- **WHEN** MusicBrainz is asked
- **THEN** the request has a User-Agent naming Tune Lad, its version and the configured contact

#### Scenario: Spacing
- **GIVEN** an Album enrichment needs three requests to MusicBrainz
- **THEN** consecutive requests, including those of another enrichment, are at least a second apart

#### Scenario: Throttled
- **GIVEN** MusicBrainz answers 503
- **THEN** it counts as unreachable for that lookup and nothing is retried

### Requirement: An Artist has a short bio
An Artist's bio SHALL be a short extract of its Wikipedia article (at most 400 characters, cut at the end of a sentence, from the article MusicBrainz links or else found by search), with `bioUrl` pointing to the article and the source `wikipedia`. A declared bio SHALL never be replaced.

#### Scenario: Extract found
- **GIVEN** an Artist with no bio and a Wikipedia article about it
- **WHEN** it is enriched
- **THEN** its bio is the article's opening sentences (at most 400 characters), with `bioUrl` and the source `wikipedia`

#### Scenario: Declared kept
- **GIVEN** a bio written by alice
- **THEN** it is unchanged whatever is found

### Requirement: A bio is generated when none is found
When no extract is found, an Artist with at least one known detail SHALL get one or two sentences generated from the details (kind, instruments, origin, active-since year, bands or members), with the source `generated`. An extract SHALL replace a generated bio, and a generated bio SHALL be written again when the details it states change. An Artist with no known detail SHALL get none.

#### Scenario: Generated from the details
- **GIVEN** a Musician with instruments flute and uilleann pipes, origin "Manchester, England", active since 1990, and no article found
- **THEN** its bio reads "Michael McGoldrick is a flute and uilleann pipes player from Manchester, England, active since 1990.", with the source `generated`

#### Scenario: Extract replaces generated
- **GIVEN** an Artist with a generated bio
- **WHEN** an article is found
- **THEN** the bio is the extract

#### Scenario: Nothing known
- **GIVEN** an Artist with no detail and no article
- **THEN** it has no bio

#### Scenario: Generated bio follows the details
- **GIVEN** an Artist with a generated bio stating origin "Donegal"
- **WHEN** an Account changes the origin to "Sligo" and the Artist is enriched
- **THEN** the generated bio states "Sligo"

### Requirement: Enrich an Artist on request
An authenticated Account SHALL ask for an Artist to be enriched with `POST /api/artists/{id}/enrich`, which asks the sources for its kind, Band members with their years, origin, active-since year, instruments, website, photo and short bio, fills only the empty ones, and answers 200 with the Artist, `filled` and `unreachable`. An unknown Artist is 404, an unauthenticated request 401, a request while one runs for the same Artist 409.

#### Scenario: Fill the gaps
- **GIVEN** an unclassified Artist "Altan" with no details and a source that describes a Band from Donegal formed in 1987
- **WHEN** alice sends the request
- **THEN** the Artist is a Band with origin "Donegal" and active since 1987, each found by that source, and `filled` lists them

#### Scenario: Declared details kept
- **GIVEN** an Artist whose origin alice wrote
- **WHEN** it is enriched and a source gives another origin
- **THEN** alice's origin remains and `filled` does not list it

#### Scenario: Photo copied
- **GIVEN** an Artist with no photo and a source image
- **WHEN** it is enriched
- **THEN** the Artist has a photo served by the app, not a link to the source

#### Scenario: Nothing found
- **GIVEN** no source knows the Artist
- **THEN** the response is 200 with an empty `filled` and the Artist unchanged

#### Scenario: Bio filled
- **GIVEN** an Artist with no bio
- **WHEN** it is enriched
- **THEN** it has a short bio, found by a source or generated

### Requirement: Albums, Artists and Tunes are enriched when added
After an Album, an Artist or a Tune is created, by an Account, an upload or a Track's tags, the system SHALL enrich it in the background with what "Enrich an Album on request", "Enrich an Artist on request" and "Enrich a Tune on request" fill, without delaying or failing its creation.

#### Scenario: A new Artist
- **WHEN** an Artist is created by an upload or by hand and a source knows it
- **THEN** its empty details are filled in the background, each marked with its source

#### Scenario: A new Album
- **WHEN** an Album with an Artist and a title is created and a source lists its tracks
- **THEN** the missing tracks are added as Catalogue Tracks in the background

#### Scenario: A Tune created by hand
- **GIVEN** an Account creates the Tune "Cooley's" with no author, Reference transcription or key
- **WHEN** a source finds one match for it
- **THEN** the empty ones are filled in the background

#### Scenario: A source is down
- **GIVEN** a source is unreachable
- **THEN** the change succeeds as without enrichment and the source is skipped

### Requirement: Albums, Artists and Tunes are enriched again when edited
After an edit, an Album, an Artist or a Tune SHALL be enriched again when its identifying input changed (an Artist's name, an Album's title or Artist, a Tune's name or Dance type), or when it still has empty details and its last attempt is at least `retry-after` old (default 7 days).

#### Scenario: Renamed
- **GIVEN** an Album was enriched under the title "Arc"
- **WHEN** an Account changes its title to "Arc (2018)"
- **THEN** it is enriched again for the new title

#### Scenario: Other edit, nothing new to find
- **GIVEN** an Artist enriched yesterday that still has no bio
- **WHEN** an Account edits its website
- **THEN** no source is asked

#### Scenario: Still incomplete after a week
- **GIVEN** an Artist whose last attempt was eight days ago and that still has empty details
- **WHEN** an Account edits any of its details
- **THEN** it is enriched again

### Requirement: Enrichment does not trigger itself
Changes made by enrichment, and Albums, Artists and Tunes created by a bulk import (the thesession.org Albums dump, the Tunes dump), SHALL NOT start enrichment. An attempt for an entity and an input SHALL be recorded when it starts, so that several events for it (a folder of files of one Album) start one search. "Search the net" SHALL always search, whatever was attempted before.

#### Scenario: A run does not start another
- **WHEN** enrichment fills an Artist's origin
- **THEN** that change starts no further enrichment

#### Scenario: A folder of files
- **GIVEN** eleven files of one new Album and one new Artist are imported
- **THEN** the Album and the Artist are each searched once

#### Scenario: Bulk import
- **WHEN** an Administrator imports the Albums dump
- **THEN** no Album or Artist it creates is searched

#### Scenario: Asked again
- **GIVEN** an Album was searched an hour ago
- **WHEN** an Account activates "Search the net" on it
- **THEN** the sources are asked again

### Requirement: Lookups run one at a time
Background enrichment of Albums, Artists and Tunes SHALL ask the sources for one entity at a time, in the order the events arrived, so a bulk upload never fans out requests to a source. A lookup waiting behind others SHALL NOT delay the change that caused it, and the queue SHALL be bounded: beyond its bound new lookups are dropped, to be retried by a later edit or by "Search the net".

#### Scenario: Several at once
- **GIVEN** a folder import creates ten Albums
- **THEN** no two lookups run at the same time

#### Scenario: Queue full
- **GIVEN** the queue is at its bound
- **WHEN** another Album is created
- **THEN** its creation succeeds, no lookup is made, and "Search the net" still works for it

### Requirement: Enrich a Tune on request
An authenticated Account SHALL ask for a Tune to be enriched with `POST /api/tunes/{id}/enrich`, which fills its empty author, Reference transcription and usual key and answers 200 with the Tune, `filled` and `unreachable`. thesession.org gives all three, by its id or a single match on name and Dance type; irishtune.info gives the key through its tune search. A source with no single match counts as unknown. An unknown Tune is 404, an unauthenticated request 401.

#### Scenario: Fill the gaps
- **GIVEN** a Tune "Cooley's" (reel) with no author, ABC or key and a single matching thesession.org tune
- **WHEN** alice sends the request
- **THEN** the Tune has those, each with its source, and `filled` lists them

#### Scenario: Key from irishtune.info
- **GIVEN** a Tune "Cooley's" (reel) with no usual key, thesession.org not knowing it, and irishtune.info's tune search giving one reel of that name in E Dorian
- **WHEN** alice sends the request
- **THEN** the Tune's usual key is E Dorian, found by `irishtune`

#### Scenario: Ambiguous
- **GIVEN** two thesession.org tunes match the name and Dance type
- **THEN** nothing is filled from it and `filled` does not list it

#### Scenario: Declared kept
- **GIVEN** a Tune whose author alice wrote
- **THEN** the author is unchanged and not in `filled`

### Requirement: Enrich a Track on request
An authenticated Account SHALL ask for the background enrichment of a Track to run again with `POST /api/tracks/{id}/enrich`, answered 202, an unknown Track being 404. It SHALL fill only what is empty, as the enrichment after an upload does.

#### Scenario: Run again
- **GIVEN** a Track whose Album could not be found when it was uploaded
- **WHEN** alice sends the request after a source has the Album
- **THEN** the response is 202 and the Track is put on the Album once found

#### Scenario: Unknown Track
- **WHEN** alice sends the request for a Track that does not exist
- **THEN** the response is 404
