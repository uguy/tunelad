# Product

<!-- impeccable:product-schema 1 -->

## Platform

web

## Users

Irish traditional musicians, learners and session players. They find recordings, see which tunes each contains, and build and learn sets from them.

## Product Purpose

Tune Lad helps musicians manage a collection of Irish and Scottish traditional tunes they want to learn or already know, taken from recordings (albums or live session audio), with as much information as possible about each tune. Drop a file or a whole directory and the app finds the Tunes in each Set, the Artist and Album, and each Tune's composer and ABC transcription, drawing on declared data, thesession.org, irishtune.info, MusicBrainz and Wikipedia. Everything is stored and searchable. The longer description is in the presentation section of the [README](README.adoc).

Success is a learner going from a recording to a new personal Set they can play and share with others.

## Positioning

Three things set it apart: recordings annotated per tune (each Track lists its Performances with order, start offset, key, variation notes and its own Transcription); Sets as first-class objects that exist on their own, are shared by reference and can mirror a Track; and a catalogue (Albums with covers, Artists with photo, details, members and bands) that fills itself from several sources while keeping what an Account declared, each found value marked with its source.

## Operating Context

Tunes are imported from thesession.org by id or in bulk from its data dump. Tracks are uploaded one by one or by directory (with the Artist and Album set per batch or per folder), or exist as Catalogue Tracks with no audio. "Search the net" completes an Album, Artist, Tune or Track on request and when one is added. Audio identification runs in a sidecar service. Music sheets are drawn from ABC notation. Pages update live through server-sent events. Domain terms follow `GLOSSARY.md`.

## Capabilities and Constraints

- Frontend: SvelteKit (static adapter, SPA fallback), Svelte 5 runes, Tailwind CSS 4, bun, in `app/`.
- Colours come only from theme tokens in `app/src/app.css`, with light and dark themes and a System option. `palette.test.ts` checks contrast.
- Keep the UI package thin, the UX optimal and accessibility best practices followed.
- Use the glossary's terms verbatim (Tune, Set, Track, Performance, Transcription...).
- Playwright e2e tests mock the API with `page.route`.

## Product Principles

- Tune-first: the unit users care about is the Tune inside a recording, not the file.
- Recording to set: every view should help move from listening to learning and building custom Sets.
- Shared by reference: Sets and catalogue data are visible to all Accounts and are never copied.
- Domain language over generic UI labels.
- Declared beats found: an Account's value is never replaced by a source's, and every found value shows where it came from.
- Every Artist, Album and Tune name leads to its page.

## Accessibility & Inclusion

Follow accessibility best practices; contrast is enforced in both themes (`palette.test.ts`, filled controls use `accent-strong`). Text is at least 12 px, dialogs and drawers are native modals with focus kept inside, results of long actions (search, import, retry) are announced in polite live regions, controls reachable by pointer are reachable by keyboard (drag to arrange has a keyboard path), and the waveform is a slider. No further product-specific standard has been set.
