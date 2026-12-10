## 1. State (specs: explore/assistant)

- [ ] 1.1 Split `app/src/lib/assistant.svelte.ts` into a per-Question `Turn` (today's state machine, unchanged) and an `Assistant` holding `available`, `probe()`, `turns`, `ask` (adds a turn, ignored while the last one is busy), `cancel`, `clear` and a cap of turns (design D1, D5); move the existing vitest tests to `Turn` and add vitest tests for: a second Question adds a turn and leaves the first unchanged, a Question while one is busy is ignored, a follow-up adds a turn, each request carries only its own text (and a repair's program and errors), the cap drops the oldest turn, `clear` empties the thread; verify the tests pass

## 2. Components (specs: explore/assistant)

- [ ] 2.1 Replace `QuestionBox.svelte` and `Answer.svelte` with a chat panel (a `role="log"` thread, a turn component with its status, Cancel and `Renderer`, a composer form with example Questions while the thread is empty), using theme tokens only and the Svelte `svelte-autofixer`; verify `bun run check` and `bun run lint` pass (design D2, D4)
- [ ] 2.2 Lay out `routes/explore/+page.svelte` with an "Ask" button that toggles the panel docked beside the Dashboards from the `lg` breakpoint and in the modal `Drawer` below it, one panel component for both, focus moved to the composer on open and back to the button on close, shown only when the assistant is enabled (design D3); verify `bun run check` passes

## 3. Tests

- [ ] 3.1 Replace `e2e/explore-assistant.test.js` cases with Playwright tests (API and SSE mocked with `page.route`) for: a thread of two turns that both stay, the progress and Cancel of a turn, repair and fallback inside their turn, a follow-up button adding a turn, a failure, the composer disabled while a turn is busy, the thread forgotten after leaving the page, nothing shown when the assistant is off, the Dashboard still usable beside the docked panel on a wide viewport, and the modal drawer with Escape and focus return on a narrow one; add a vitest or e2e check that the log is a live region and the composer keeps the focus after sending; verify `bun run test:e2e` passes and `bun run format` is clean

## 4. Finish

- [ ] 4.1 Update the README features line and `app/README.md` if the Explore page is described there; run `./mvnw clean verify`; verify it passes. Commit as `feat(ui): ask in a chat dialog on the explore page`
- [ ] 4.2 Archive the change on the feature branch (`/openspec-archive-change`), then push and open a PR titled `feat(ui): ask in a chat dialog on the explore page`; verify the PR body says the thread is display only (no earlier turn reaches the model) and is not stored
