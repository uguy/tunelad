## Context

`app/src/routes/tracks/+page.svelte` renders the header as `flex-wrap items-end justify-between`: title and collection
links in the left column, Upload on the right, bottom-aligned. The search form is a `rounded-full` input with an
absolutely positioned accent Search button, full width.

## Decisions

- **Layout**: row 1 is the title with Upload at the end, `items-center`; row 2 is the segmented collection links;
  row 3 is the search form. Wrapping keeps it usable at 360 px.
- **Collection tabs**: a small `CollectionTabs.svelte` (props: `current?: 'favourites' | 'playlists'`) rendering the
  `nav[aria-label=collections]` with outlined segments (`border-line`, `bg-surface`, `text-ink`), the current one on
  `bg-surface-sunken`/accent tokens with `aria-current="page"`. Only `/tracks` mounts it (other pages out of scope).
  Existing tokens only; if a new token is needed, add it to `app.css` and the palette test.
- **Search**: `rounded-md` input, `shadow-none`, `border-line`; Search button becomes `btn-quiet`-sized inside the field,
  keeping `id="search-track-btn"` and its aria-label so e2e selectors stay valid. Search behaviour is untouched.
- No REST change, so no OpenAPI change. No blocking calls involved.

## Risks

- Palette test breaks on raw colours: use tokens only.
- e2e `collections.test.js` asserts the link texts and hrefs; those stay unchanged.
