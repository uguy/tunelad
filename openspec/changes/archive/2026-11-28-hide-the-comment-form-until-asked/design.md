## Context

`Comments.svelte` renders the post form for any signed-in Account. See proposal.md - Why. The change is local to this component, shared by the Tune, Set and Track views.

## Goals / Non-Goals

**Goals:** hide the form behind a button, with correct focus handling.
**Non-Goals:** any change to the service, the API or the edit form.

## Decisions

- **Local `composing` state** (`$state(false)`) toggles between the button and the form. The component is mounted per subject, so the state resets with it; no shared store is needed.
- **Focus by `bind:this`**: a textarea reference focused after the form renders (`tick()` or an `$effect`), and a button reference focused after the form closes. Native `autofocus` is avoided: it does not fire when an element is inserted later and focus must also return to the button.
- **Close on success only**: `post` closes the form when `change()` succeeds; on failure the form, the text and the error stay. Cancel clears the text and the error.
- **Same label, new role**: the button is named *Add a comment*; the textarea keeps an accessible name (*Comment*) so the two are not confused. The Post/Cancel buttons use the existing `btn-accent` and `btn-quiet` classes.
- Alternative considered: `<details>`. Rejected: focus return and closing after a post need scripting anyway.

## Risks / Trade-offs

- [e2e and unit tests use the always-open field] → update them to click *Add a comment* first.
- [Focus lost when the form unmounts] → the button reference is focused explicitly after closing.
