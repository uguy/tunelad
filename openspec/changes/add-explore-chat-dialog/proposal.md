# Proposal

## Why

The Explore page has a single Question box that shows one answer at a time: asking again replaces the previous answer, so an Account cannot look back at what it asked, compare two answers, or keep an answer open while reading a Dashboard. A chat dialog is the familiar way to ask in natural language and keep the exchange in view.

## What Changes

- Replace the Question box and the single answer area on `/explore` with a chat dialog: a side panel beside the Dashboards that holds the conversation as a thread of turns, newest at the bottom.
- Each turn shows the Account's Question and its answer: an OpenUI Lang program rendered with the existing components, or plain text when the answer is text (a definition, or no query fits). Queue position, Cancel, the single automatic repair, the plain-text fallback and the follow-up buttons keep working, per turn.
- Thread UI only: each Question is still answered on its own. The model receives no earlier turn, and the backend, the API and the prompt do not change.
- The thread lives in the page only (memory): it is not stored in the browser or on the server, and it is forgotten when the Account leaves `/explore` or reloads.
- The panel is shown only when the assistant is enabled, as the Question box is today. It is not modal on a wide screen, so the Dashboard stays readable and usable beside it; on a narrow screen it opens as a modal drawer.
- Remove `QuestionBox` and the single-answer `Answer` component, and turn the singleton `AssistantState` into a thread of per-Question states.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `explore/assistant`: the requirement "Question box on the Explore page" becomes a chat dialog with a thread of turns, per-turn status and actions, and accessibility rules; the rest of the capability (queue, limits, cache, repair, fallback, privacy) is unchanged.

## Impact

- Frontend only (`app/`): `assistant.svelte.ts` (state per turn plus a thread), `explore/QuestionBox.svelte` and `explore/Answer.svelte` (replaced by a chat panel, a turn and a composer), `routes/explore/+page.svelte`, their vitest and Playwright tests.
- No change to the REST API, OpenAPI, the prompt, Valkey, the model or ADR 0013: what leaves the server is still only the Question text and a repair's errors.
- Builds on the `add-explore-generative-ui` change (PR #991) and its `explore/assistant` spec, so this change is stacked on that branch until it merges.
