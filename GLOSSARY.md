# Tune Lad

A collection of traditional Irish music: recordings annotated with the tunes they contain, so that people can build and learn new sets from them.

## Language

### Music

**Tune**:
A traditional Irish piece, identified by details that never change between recordings: name, aliases, author and Dance type. It may carry a usual key as a hint, and one Reference transcription. Imported from thesession.org by id, which it then keeps, or in bulk from its data dump by an Administrator (first setting only, with the composer as author); an Account can create one by hand when no source matches.
_Avoid_: Piece, melody, Setting

**Dance type**:
The kind of Tune: jig, reel, hornpipe, slide, polka and so on.
_Avoid_: Rhythm, genre

**Set**:
An ordered sequence of Tunes played one after another, such as a set of reels, with an optional name. It comes either from a Track (it mirrors that Track's Performances and follows the Track) or from an Account, its owner, who creates and edits it, with Tunes they play or not. It exists on its own, with or without recordings. Every Set is visible to all Accounts; an Account can share a Set by adding it to its own sets, never by copying it. Two Sets may hold the same Tunes.
_Avoid_: Suite, medley, plan, Prepared set

**Track**:
A recording, by one Artist, of a Set (a single Tune counts as a Set of one) once it has one: a Track uploaded from its audio file alone has no Set yet. Its audio file is the only required part of an uploaded Track; it always has a title (the file name until the file's tags give a better one). A Track with no audio is a Catalogue Track. It carries a title, a description, tags and a source (where the recording comes from, as free text).
_Avoid_: Song, media

**Artist**:
A musician or a band that performs Tracks: a Musician, a Band, or not yet classified (as when imported by name only). A shared record, created on first use and matched by name, ignoring case and surrounding whitespace. Any Account can classify an Artist and edit a Band's members.
_Avoid_: Performer, brand

**Band**:
An Artist made of several Musicians, its members. A Band is never a member of another Band.
_Avoid_: Group

**Musician**:
An Artist who is one person, and who may be a member of Bands.
_Avoid_: Player

**Performance**:
One Tune as played in one Track (or, when imported from a recording whose tune is not in the catalogue, only the listed tune name: it is unresolved and belongs to no Tune): its order and start offset in the Track, its own key, notes on melodic variation, and its Transcription. This is where an interpretation is kept, since each recording of a Tune may differ.
_Avoid_: Version, rendition

**Transcription**:
The ABC notation of a Performance, from which the music sheet is drawn. Shown on the Tune detail view for each Performance.
_Avoid_: Sheet, score

**Reference transcription**:
The ABC notation a Tune carries on its own, imported from a source such as thesession.org. It is not from any recording, and a Performance's Transcription takes precedence over it.

### Identification

**Identification**:
The automatic analysis of a Track's audio, run in the background after upload. It reads the file's tags (title, artist, album, comment) to fill the Track's fields that no Account provided, and proposes where each Tune of its Set starts, by recognising the Tunes in the audio (Transcriptions are still written by hand). A Track's Performances are pending (not analysed yet, or the analysis could not be done), identified (proposed by the machine), nothing found (an analysis finished without hearing the Tune) or corrected (edited by an Account); manual corrections are never overwritten by a re-run. For a Track that has no Set, Identification listens for any Tune and derives the Set itself: the Tunes it is confident about (importing from thesession.org those the catalogue lacks), in the order first heard, become the Track's Set, found or created like any Set, with one identified Performance each. A Set is given once, and never replaces one an Account chose.
_Avoid_: Recognition, tagging

### People and lists

**Account**:
A person using Tune Lad, created the first time their identity authenticates.
_Avoid_: User

**Owner**:
The Account that uploaded a Track. Only the Owner or an Administrator may change the Track and its Performances.

**Administrator**:
An Account that currently holds the identity provider's admin role. A role of the session, not a stored property of the Account.

**Playlist**:
A named, ordered, private list of Tracks that an Account groups for listening. It holds Tracks, not Tunes, because Tracks carry the audio.

**Favourite**:
A Track an Account has marked, listed most recent first. Private to the Account.

**Repertoire**:
The Tunes an Account says it plays. Visible to every Account, so that others can see who plays a Tune and build Sets around what someone already plays.
_Avoid_: Tunebook

**Comment**:
A remark an Account leaves on a Track, a Tune or a Set: flat plain text, readable by anyone, posted by an Account. Only its author or an Administrator edits or deletes it. It goes with its Track (a Set's or Tune's Comments will go with them once they can be deleted).
_Avoid_: Review, note

**Account's sets**:
The Sets an Account created plus the Sets it added by reference. This is what others read to see what someone plays.

### Catalogue

**Album**:
A release by one Artist grouping Tracks, with a title and optionally a cover and a release date. Imported from thesession.org recordings or created by hand.

**Provenance**:
Who set a stored value: an Account (declared) or a Source (found). A found value fills an empty one but never replaces a declared one, and an Account's edit always wins over a later import. Kept on an Album's cover and release date, an Artist's kind, a Band's members and a Track's title, description, Artist and Album: what an Account gave or edited is declared, what the audio's tags say is found.
_Avoid_: Origin, author

**Source**:
A place enrichment asks, in the background, for what a Track lacks: declared data, declared Albums, then thesession.org, irishtune.info, Wikipedia and Spotify, in a fixed order. The first Source that answers wins and answers are never merged; a Source that is down is skipped.
_Avoid_: Provider, origin

**Session recording**:
A Track declared by an Account to come from a live session rather than a release, so it belongs to no Album and none is looked for. Declared, never inferred: a Track whose Album is simply not known yet is not a Session recording. Declared at upload, for a file or a whole imported directory.
_Avoid_: Live track, unreleased track

**Catalogue Track**:
A Track that has no audio yet, only a place on an Album. Audio uploaded later can be attached to it, by choosing it at upload or accepting a suggestion (same Artist, matching title); the uploader then becomes its Owner. It has a Set only when all its Performances are resolved.

**Track to review**:
A Track that is neither a Session recording nor a Catalogue Track and lacks an Album or a Set: what the import could not complete. A derived filter, never stored: a Track leaves it as soon as it has an Album and a Set, or is declared a Session recording. Listed by the Tracks page's "To review" filter.
_Avoid_: Incomplete track, broken track

### Behaviour

**Live update**:
A notice to a connected browser that something it displays (a Track, Tune, Set, Performance, Favourite, Playlist or Comment) has changed.

### Exploring

**Dashboard**:
A fixed statistics view of the catalogue, such as the Dance type distribution or the Tunes most often played together in Sets. Computed by the system from the catalogue and the same for every Account, apart from figures about the Account's own lists. It needs no model.
_Avoid_: Report, chart page

**Question**:
A free-text request an Account makes on the Explore page, answered with an OpenUI Lang program written by a model, which names queries the browser then runs: the same queries as the Dashboards. The model never receives query results. It belongs to the Account that asked it, is answered in the background (it may wait in a queue), can be cancelled, and is never kept beyond a short while. Every figure in its answer comes from a query the system ran, never from text the model wrote.
_Avoid_: Prompt, chat, search

## Relationships

- A **Track** is a recording of one **Set** and contains one **Performance** per Tune of that Set, in order.
- A **Performance** is of exactly one **Tune**; a **Tune** has many Performances, one per recording.
- A **Set** is a sequence of **Tunes**. A Track-derived Set has exactly one **Track**; an Account-created Set has an owner and no Track.
- A **Band** has many **Musicians**; an **Artist** performs many **Tracks**.
- A **Track** stored before Sets existed has no **Set** and no **Performances** yet.
- Deleting a **Track** removes it from every **Playlist** and **Favourite**.
