## Context

`.btn-accent` is `bg-accent text-on-accent hover:bg-accent-strong`. `accent` (#ea580c) gives white only 3.56:1.
`accent-strong` (#c2410c) gives 5.2:1 and is already tested at 4.5, but it is also the current hover colour.

## Decisions

- **Resting colour `accent-strong`, hover `accent-deep`.** A new token `--accent-deep` (#9a3412, orange-800, about
  7.3:1 with white) in both themes, exposed as `--color-accent-deep`. Keeps the hover visibly darker. Alternative
  (large bold text) rejected: it would enlarge every button.
- **Icons keep `accent`.** Play buttons keep `bg-accent hover:bg-accent-strong`; their pair stays at 3:1.
- **Scope of text uses.** Besides `.btn-accent`, switch `file:bg-accent` on the upload page and the active tab in
  `AbcViewer.svelte` (both 14px text). Avatar initials (12px bold, decorative beside the account name) stay out of
  scope per the proposal.
- **Tests.** Add `['on-accent', 'accent-deep', 4.5]` to `palette.test.ts`; keep `on-accent`/`accent-strong` at 4.5
  (now the text-button resting pair) and relabel the `on-accent`/`accent` pair as icons only. A comment ties each
  pair to its use.
- No blocking calls, no REST or OpenAPI change.

## Risks

Buttons look slightly darker/browner; the README screenshot may need retaking. Mitigated by checking light and dark
screenshots.
