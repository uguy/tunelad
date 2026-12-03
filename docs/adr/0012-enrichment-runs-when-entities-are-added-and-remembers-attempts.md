---
status: accepted
---

# Enrichment runs when Albums, Artists and Tunes are added or edited, one at a time, and remembers its attempts

ADR 0003 has enrichment follow a Track: it runs after an upload and again by hand. An Account who adds an Album, an Artist or a Tune by hand, or edits one, got nothing until they asked ("Search the net"), and the Albums and Artists that an upload creates were searched only through the Tracks that named them. Enrichment now also runs by itself for the Albums, Artists and Tunes that an Account or an upload adds or edits, with what the on-request searches fill (an Album's track list, release date and cover, an Artist's details and bio, a Tune's author, transcription and key).

## Decisions

**D19. It follows the change events, which say where a change came from.** `AlbumChanged`, `ArtistChanged` (an Artist is announced when it is created too) and `TuneChanged` carry an `origin`: `ACCOUNT` (an Account created or edited it), `UPLOAD` (an upload or the tags read from its audio), `ENRICHMENT` (what a source found, stored through `track`'s and `tune`'s commands) or `IMPORT` (the thesession.org Albums and Tunes dumps, and a Tune read whole from thesession.org by its id). `enrichment` reacts to `ACCOUNT` and `UPLOAD` only, so it can listen to the events it also causes without looping and a bulk import of thousands of Albums never turns into thousands of searches. `enrichment` may depend on `tune::event` for this; `Origin` lives in `infrastructure`, which every module already uses. The listeners are `@SlowModuleListener`s that only queue the entity, so the change that caused them never waits for, or fails with, a lookup. `tunelad.enrichment.automatic=false` switches them off; "Search the net" is unaffected and always searches.

**D20. Attempts are remembered, claimed before a search starts.** A table `enrichment_attempts(kind, entity_id, input_hash, attempted_at)` keeps the last automatic search of each entity and what it was searched by (a hash of its identifying input: an Artist's name, an Album's Artist and title, a Tune's name and Dance type, ignoring case and spacing). A search is claimed with one `INSERT ... ON CONFLICT DO UPDATE ... WHERE` statement that wins when the entity was never searched, when its input changed (a renamed Album is searched again at once), or when it still has empty details and its last attempt is at least `tunelad.enrichment.retry-after` old (default 7 days); of two claims for the same entity and input, the primary key lets exactly one win, on one instance or several. A folder of eleven files of one new Album therefore starts one search of the Album and one of its Artist, and an edit of something else changes nothing. The attempt is recorded by the claim itself, when the search starts, so a lookup that fails is not retried before `retry-after` (a later rename or "Search the net" is the way to ask again).

**D21. One lookup at a time, on a bounded queue.** The listeners put the entity (not its data: it is read again when its turn comes, so an entity edited meanwhile is searched as it then is) on a bounded queue of 100, which one lane (`Sinks.many().unicast()` with a bounded queue, emptied by `concatMap` with a prefetch of one) empties in the order of the events, so a bulk upload never fans out requests to a source. An entity already waiting is not queued twice. Beyond the bound the new entity is dropped with a warning, which fails nothing: a later edit or "Search the net" asks again. The lane, the MusicBrainz gate (one request at a time, a second apart) and the unchanged per-source timeouts are what keep the sources politely treated. A background search runs the same services as the on-request ones, as the system (the Sets of the Tunes it finds are created by a `system` account), and skips an entity for which an Account's own request runs at that moment.

## Considered options

- **Search in the listener, with `block()`** as the Track pipeline does: rejected, one slow source would hold an executor thread per upload and nothing would bound the requests to a source.
- **Search on the change itself, in its transaction**: rejected, a slow or failing source would delay or fail the Account's own change.
- **Remember attempts in memory**: rejected, a restart or a second replica would search everything again, and the claim could not be atomic across instances.
- **Claim when the entity is queued**: rejected, an entity dropped from a full queue would then count as searched; claiming when its turn comes keeps "dropped" meaning "asked again later".
- **Only `ACCOUNT` and `UPLOAD` events with no `origin` on the event** (listen to everything and compare with what enrichment last stored): rejected, fragile and racy; the publisher knows where the change came from.
- **An unbounded queue**: rejected, a very large import would hold every entity in memory for hours; a dropped one costs a button press.

## Consequences

- Adding or editing an Album, an Artist or a Tune now sends requests to third parties in the background, one entity at a time, with the same User-Agents as before (a generic one, and the configured contact for MusicBrainz, ADR 0011) and no retries; `tunelad.enrichment.automatic=false` stops it.
- The `enrichment` module owns a table, and refers to the entities by id only, with no foreign key across modules. A deleted entity leaves a small row behind.
- An Artist or an Album that is complete is claimed once and not again until its input changes; an incomplete one is searched again by an edit once a week at most.
- An entity created by a bulk import is searched only when an Account edits it or asks for it.
- The Tunes that background searches find are created by the `system` account.
