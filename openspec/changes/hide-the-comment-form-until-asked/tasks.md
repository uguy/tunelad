## 1. Hide the comment form until asked

- [x] 1.1 Branch `feat/hide-comment-form` from an up-to-date `main` (already created); verify with `git branch --show-current`
- [x] 1.2 In `app/src/lib/Comments.svelte`, show an *Add a comment* button for signed-in Accounts, reveal the form with focus on the text field, add *Cancel*, close with focus back on the button after a successful post or Cancel, keep the form on a refused post, and keep the anonymous hint; check with `svelte-autofixer` until clean
- [x] 1.3 Update `Comments.svelte.test.ts` for hidden by default, reveal and focus, cancel, close after post, form kept on refusal, no button when anonymous; verify with `cd app && bun run test`
- [x] 1.4 Update `app/e2e/comments.test.js` and any other e2e test that posts a Comment (`track-ownership`, `track-performances`, `live-updates`, `recorded-by`) to reveal the form first; verify with `./mvnw verify` e2e or the Playwright run
- [x] 1.5 `GLOSSARY.md` needs no change (no term changed); `cd app && bun run format`. Commit: `feat(ui): hide the comment form until asked`

## 2. Ship

- [ ] 2.1 Run `./mvnw clean verify` and see it pass
- [ ] 2.2 README.adoc features: update only if the Comments line describes the form
- [ ] 2.3 Archive the change on the branch (`/openspec-archive-change`), then open the PR titled `feat(ui): hide the comment form until asked` with `Closes #874` in the body
