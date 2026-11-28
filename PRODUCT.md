# Product

<!-- impeccable:product-schema 1 -->

## Platform

web

## Users

Irish traditional musicians, learners and session players. They find recordings, see which tunes each contains, and build and learn sets from them.

## Product Purpose

Tune Lad is a collection of traditional Irish music recordings annotated with the tunes they contain, so people can build and learn new sets from them. Success is a learner going from a recording to a set they can play.

## Positioning

Two things set it apart: recordings annotated per tune (each Track lists its Performances with order, start offset, key, variation notes and its own Transcription), and Sets as first-class objects that exist on their own, are shared by reference and can mirror a Track.

## Operating Context

Tunes are imported from thesession.org by id or in bulk from its data dump. Tracks are uploaded from audio files or exist as Catalogue Tracks with no audio. Audio identification runs in a sidecar service. Music sheets are drawn from ABC notation. Pages update live through server-sent events. Domain terms follow `GLOSSARY.md`.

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

## Accessibility & Inclusion

Follow accessibility best practices; contrast is enforced in both themes. No further product-specific standard has been set.
