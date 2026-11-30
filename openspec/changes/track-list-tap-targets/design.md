## Context

Controls are Tailwind-styled `<button>`/`<a>` elements, many with `text-xs` and no padding. The audit sizes come from
the rendered page at 390 and 1280 px. Edit and Delete of a Track now sit in a menu opened by a kebab trigger
(`kebabClass`, `lib/ui/menuItem.ts`), so the trigger and the menu items are what to size.

## Decisions

- **Hit area, not visual size.** Add a pseudo-element (`relative` + `after:absolute after:-inset-*`) or padding with
  negative margin, so tight controls (tag chips, More) keep their look. Expose it as one Tailwind component/utility in
  `app.css` (e.g. `.hit-area`) with a coarse-pointer variant (`@media (pointer: coarse)`: min-height 44 px; fine
  pointer: 24 px minimum), instead of repeating classes per control.
- **Pseudo-elements must not overlap neighbours.** Where chips or toggles sit in a wrapped flex row, grow the row gap
  or give each control vertical padding on touch rather than extending pseudo-elements into siblings. More toggle takes
  the full row height.
- **Menu items and form buttons** (`menuItemClass`, Identify again, comment Edit/Delete trigger, Create) get
  `min-h-11` on touch.
- **Footer links**: inline padding (`py-3`, `inline-block`) so they reach 24 px on desktop and 44 px on touch.
- Frontend only: no blocking-call, REST or OpenAPI impact. Colours stay theme tokens, so `palette.test.ts` is unaffected.

## Risks

- Larger touch padding can make the card taller on a phone; check `responsive.test.js` and `track-card-contrast`
  still pass and the screenshot stays reasonable.
- Playwright bounding boxes ignore pseudo-element hit areas: the e2e test measures the element box (padding-based
  sizing) or checks `elementFromPoint` at the pseudo-element edges. Prefer padding where the element box can carry it.
