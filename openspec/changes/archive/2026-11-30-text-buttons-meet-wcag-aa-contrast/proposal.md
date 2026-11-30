Issue: #890

## Why

`.btn-accent` (Upload, Search, Post and every other text button) sets white 14px semibold text on `--accent` #ea580c:
3.56:1 in both themes, under the 4.5:1 that WCAG AA (SC 1.4.3) asks of normal text. It passes only because
`palette.test.ts` checks `on-accent` / `accent` at 3, the floor for icons and large text, and `app.css` itself says
text-sized uses should not sit on `accent`. The play buttons are icons and are fine at 3:1.

## What Changes

- Text buttons rest on `accent-strong` (#c2410c, 5.2:1 with white) instead of `accent`; `accent` stays for icon-only
  controls (play buttons) and non-text fills.
- Their hover moves to a new, darker token `accent-deep` so the hover stays distinct (it used `accent-strong`, now
  the resting colour); the new pair `on-accent` / `accent-deep` is tested at 4.5.
- The other text-sized labels on `accent` follow: the native file button on the upload page and the selected tab of
  the music sheet viewer.
- `palette.test.ts` gains the text-button pairs at 4.5 and the `app.css` header comment is corrected.

Affects the UI only (module `track` pages, shared `app.css`); no REST API change, not breaking.

## Out of scope

- Icon-only controls (play buttons, player bar), the avatar initials and the progress bar stay on `accent`.
- Retuning the palette or the `accent` value itself.
- Other audit findings on the Track list.

## Impact

`app/src/app.css`, `app/src/lib/palette.test.ts`, `app/src/lib/AbcViewer.svelte`,
`app/src/routes/tracks/upload/+page.svelte`, README screenshot if it shows a text button.
Suggested PR title: `fix(ui): meet WCAG AA contrast on accent text buttons`.
