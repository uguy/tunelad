## Context

`/explore` has one `AssistantState` singleton (phase, text, program, position, repairing) driving `QuestionBox` and a single `Answer`. Asking again replaces the answer. The backend (`/api/explore/questions`, SSE events, one running Question per Account, queue, cache, repair) already answers one independent Question per request and needs nothing new for a thread. `ui/Dialog.svelte` always uses `showModal()`, and `ui/Drawer.svelte` is a modal panel on the end edge, so neither fits a panel that must leave the Dashboard usable.

## Goals / Non-Goals

**Goals:** a thread of turns in a side panel; per-turn status, Cancel, repair, fallback and follow-ups; keyboard and screen-reader use; no backend change.

**Non-Goals:** sending earlier turns to the model (decided: thread UI only; it would change ADR 0013's account of what leaves the server and the prompt); storing or syncing the thread; several Questions at once (the server allows one running Question per Account); editing or re-asking a past turn.

## Decisions

### D1. A thread is a list of per-Question states
Split today's `AssistantState` in two: a `Turn` (the current per-Question machine: phase, text, program, position, repairing, message, stream, repair, judge) and an `Assistant` that holds `available`, `probe()`, `turns: Turn[]`, `ask(text)` (adds a turn and starts it, ignored while the last turn is busy), `cancel()` (the busy turn) and `clear()`. The existing logic moves into `Turn` unchanged, so its vitest tests move with it and only the thread behaviour is new. `busy` is the last turn's, which is how "one Question at a time" is enforced in the composer; the server stays the authority (429, one running Question per Account).
*Alternative: keep the singleton and copy its fields into a list when a Question ends.* Rejected: a finished turn must keep rendering its program and a repair mutates it, so the state belongs to the turn.

### D2. Each turn renders its own Renderer
A turn renders `Renderer` with its program and `isStreaming` of its own, keyed by turn, with the same `toolProvider` and a follow-up-only `onAction` that appends a turn. Rendered turns run their queries when mounted; they are not refreshed on live events (an answer is a snapshot of the moment it was read, as a Dashboard is on load), which also keeps a long thread from re-running every query on each event. Text answers (a program with no query) render as before.

### D3. A non-modal docked panel, a modal drawer on narrow screens
A button "Ask" in the page header toggles an `<aside aria-label="Assistant">` docked beside the Dashboards on wide screens (a two-column layout from the `lg` breakpoint, the Dashboard column keeping its own scroll), and the same content opens in the existing modal `Drawer` below it. The panel content is one component used in both places, so the thread is the same whichever is shown. A media query chooses between them, and the thread lives in the page-level state, so resizing never loses it. *Alternative: always the modal `Drawer`.* Rejected: its backdrop and inert page would stop the Account from comparing an answer with the Dashboard, which is the reason for a side panel.

### D4. Accessibility
The thread is `role="log"` with `aria-live="polite"` and `aria-relevant="additions"`; a turn's status line is announced, and a streaming program is inside `aria-hidden`-free markup but marked `aria-busy="true"` until the stream closes so it is read once. The composer is a form with a labelled text field (Enter sends, Shift+Enter is not needed for a single line), the focus stays in it after sending, new answers scroll into view only when the Account was already at the bottom, and opening the panel focuses the composer. The narrow-screen drawer inherits `Dialog`'s focus trap, Escape and focus return. Colours come from theme tokens, so `palette.test.ts` keeps passing.

### D5. No persistence
The thread is in memory in the page state and is cleared on leaving `/explore` (as `clear()` does today). Storing Questions in the browser would keep what an Account asked on a shared machine; the server stores a Question only for its TTL, which is not a history. A history is a later change with its own privacy decision.

## Risks / Trade-offs

- A long thread of Renderers holds many components and their query results: cap the thread at a number of turns (for instance 20) and drop the oldest, saying so.
- The two layouts (docked and drawer) double the e2e cases: cover each at one viewport size and share the content component.
- Without earlier context, "now only reels" does not work; the empty-state hint and the follow-up buttons say that each Question stands alone.

## Migration Plan

Frontend only, behind the existing assistant flag (nothing to migrate). The change is stacked on `add-explore-generative-ui` (PR #991): branch from it, or from `main` once it has merged.

## Open Questions

- The thread cap (20 is a guess) and whether to offer "Clear conversation".
