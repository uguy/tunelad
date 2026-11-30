Issue: #880

# Proposal

## Why

The design of the Track list, the home page, is reported as bad: it packs a Track's details, comments and Performances into one view. Redesigning without a diagnosis risks fixing the wrong things, so we audit first and turn each defect into its own issue.

## What Changes

- Retake the page screenshots with `docs/images/screenshots.mjs` (light and dark theme) as the audit baseline, reading `PRODUCT.md` and `DESIGN.md` for intent.
- Apply the `frontend-design` skill to the Track list and record concrete defects under density, hierarchy, spacing and dark theme (and accessibility where seen).
- Publish one GitHub issue per defect as a sub-issue of #880 (`gh issue create --parent 880`), each stating the observed problem, the affected component, and a suggested PR title; labelled for triage.
- Keep `app/src/lib/palette.test.ts` and the Playwright mocks green: the audit changes no UI code.
- Use `GLOSSARY.md` terms verbatim (Track, Performance, Tune, Set, Transcription).

## Capabilities

### New Capabilities

None.

### Modified Capabilities

None. No requirement changes, so the change sets `skip_specs: true`.

## Impact

- Module: UI only (`app/src/routes/tracks`, `app/src/lib`); no backend module, no REST API change, nothing breaking.
- Deliverables: updated screenshots in `docs/images`, and the defect sub-issues on GitHub.
- PR title: `docs(ui): audit the track list design`.

## Out of scope

- Fixing any defect or redesigning the Track list (each defect issue goes through its own slice).
- Other pages (Tunes, Sets, Albums): follow-up audits once the Track list is done.
- New theme tokens or palette changes.
