---
name: Tune Lad
description: A tidy, warm notebook for Irish tune recordings and the sets built from them.
colors:
  accent: "#ea580c"
  accent-strong: "#c2410c"
  accent-ink: "#c2410c"
  accent-soft: "#ffedd5"
  on-accent: "#ffffff"
  ink: "#1f1f24"
  ink-muted: "#5c5c66"
  header: "#1f1f24"
  on-header: "#ffffff"
  surface: "#ffffff"
  canvas: "#f2f2f2"
  line: "#e5e5e5"
  wave: "#8d8d97"
  danger: "#b91c1c"
  danger-soft: "#fef2f2"
  danger-line: "#fecaca"
  success: "#15803d"
typography:
  display:
    fontFamily: "Inter, ui-sans-serif, system-ui, sans-serif"
    fontSize: "1.875rem"
    fontWeight: 700
    lineHeight: 1.2
    letterSpacing: "-0.01em"
  title:
    fontFamily: "Inter, ui-sans-serif, system-ui, sans-serif"
    fontSize: "1.125rem"
    fontWeight: 700
    lineHeight: 1.4
    letterSpacing: "-0.01em"
  body:
    fontFamily: "Inter, ui-sans-serif, system-ui, sans-serif"
    fontSize: "0.875rem"
    fontWeight: 400
    lineHeight: 1.5
  label:
    fontFamily: "Inter, ui-sans-serif, system-ui, sans-serif"
    fontSize: "0.75rem"
    fontWeight: 500
    lineHeight: 1.33
rounded:
  sm: "0.25rem"
  md: "0.375rem"
  full: "9999px"
spacing:
  sm: "0.5rem"
  md: "1rem"
  lg: "1.5rem"
components:
  button-accent:
    backgroundColor: "{colors.accent}"
    textColor: "{colors.on-accent}"
    rounded: "{rounded.full}"
    padding: "0.5rem 1rem"
  button-accent-hover:
    backgroundColor: "{colors.accent-strong}"
  button-quiet:
    backgroundColor: "{colors.surface}"
    textColor: "{colors.ink}"
    rounded: "{rounded.full}"
    padding: "0.5rem 1rem"
  card:
    backgroundColor: "{colors.surface}"
    textColor: "{colors.ink}"
    rounded: "{rounded.md}"
  header:
    backgroundColor: "{colors.header}"
    textColor: "{colors.on-header}"
    height: "3.5rem"
---

# Design System: Tune Lad

## Overview

**Creative North Star: "The Session Notebook"**

Tune Lad looks like a well-kept notebook for learning tunes: practical, tidy and a little warm. White cards sit on a soft grey canvas under a dark header, and a single orange accent marks the actions that matter (play, add, save). Everything else stays neutral so the recordings, tune names and sheet music are what you read.

The voice is approachable rather than austere: rounded pill buttons, friendly Inter type, and gentle layered depth where the header and cards lift softly off the canvas. It never decorates; warmth comes from shape and a single colour, not ornament. Both a light and a dark theme are first-class and share the same tokens.

**Key Characteristics:**
- One orange accent on neutral surfaces; accent for action, never for decoration.
- Dark header over a grey canvas with white cards in light theme; the same roles invert in dark theme.
- Pill-shaped actions, softly rounded cards with a hairline ring and faint shadow.
- Dense, scannable lists at small text sizes (0.875rem is the working size).
- Contrast verified by `palette.test.ts` in both themes.

## Colors

A restrained neutral palette with one orange accent, expressed as CSS variables per theme and exposed as Tailwind tokens. Values below are the light theme; dark theme swaps the neutrals and lifts the accent ink.

### Primary
- **Session Orange** (#ea580c): play buttons, primary actions, focus outlines. White icons and large text on it reach 3:1.
- **Burnt Orange** (#c2410c): hover state of the accent and text-sized accent ink on light surfaces (4.5:1).
- **Hearth Tint** (#ffedd5): soft accent backgrounds such as selected or highlighted rows.

### Neutral
- **Charcoal Ink** (#1f1f24): body text, and the header bar background.
- **Muted Slate** (#5c5c66): secondary text, placeholders.
- **Paper White** (#ffffff): cards and form fields (`surface`).
- **Soft Grey Canvas** (#f2f2f2): page background.
- **Hairline Grey** (#e5e5e5): borders, rings, dividers.
- **Waveform Grey** (#8d8d97): unplayed audio waveform.

### Status
- **Alarm Red** (#b91c1c) with its soft (#fef2f2) and line (#fecaca) companions: errors and destructive actions.
- **Fern Green** (#15803d): success.

**The Tokens Only Rule.** Components use theme tokens (`bg-surface`, `text-ink`, `bg-accent`, `border-line`), never raw colours or `dark:` pairs. `palette.test.ts` fails the build otherwise.

**The One Voice Rule.** The accent marks action. If everything is orange, nothing is.

**The Accent Ink Rule.** Text-sized orange uses `accent-ink`, not `accent`, so it clears 4.5:1 on its theme's surface.

## Typography

**Display, Body and Label Font:** Inter (with ui-sans-serif, system-ui, Segoe UI, Roboto, Arial fallbacks)

**Character:** A single clean sans at small sizes, with bold weight and slight negative tracking carrying hierarchy instead of a second family.

### Hierarchy
- **Display** (700, 1.875rem / `text-3xl`, 1.2): page headings.
- **Title** (700, 1.125rem / `text-lg`, 1.4): brand name, card and section titles.
- **Body** (400-500, 0.875rem / `text-sm`, 1.5): lists, metadata, form text; the dominant size.
- **Label** (500, 0.75rem / `text-xs`): secondary metadata, timestamps, counts.

**The Small Is Normal Rule.** Working text is 0.875rem; only page headings go large. Do not inflate list text.

## Layout

Content is centred in a `max-w-7xl` container with responsive gutters (0.5rem on mobile, 1.5rem from `sm`, 2rem from `lg`). A sticky 3.5rem header carries navigation; on mobile it collapses to a menu with 44px touch targets. Pages are lists and detail views on the canvas, with a persistent player bar. Spacing follows Tailwind's 4px scale; common steps are 0.5rem, 1rem and 1.5rem. Long lists load by infinite scroll.

## Elevation & Depth

Hybrid, tonal first with soft lift. Depth comes mainly from the contrast of white surface on grey canvas, reinforced by a hairline ring (`ring-1 ring-line`) on cards. The header and cards also lift gently with a soft shadow.

### Shadow Vocabulary
- **Header lift** (`shadow-md`): the sticky header over scrolling content.
- **Card lift** (`shadow-sm` + 1px `line` ring): cards and panels at rest.

**The Soft Lift Rule.** Shadows are faint and ambient, never dramatic; the ring carries the edge in dark theme where shadows vanish.

## Shapes

Two silhouettes: pills for actions (`rounded-full`) and softly rounded rectangles (`rounded-md`, 0.375rem) for cards, menus and icon buttons. Small radii (`rounded-sm`, 0.25rem) are rare. Borders are 1px hairlines in `line`. Avatars and artwork follow the same rounded language.

## Components

### Buttons
- **Shape:** full pill (9999px), 0.5rem 1rem padding, 0.875rem semibold text.
- **Accent (`btn-accent`):** orange background, white text; hover shifts to Burnt Orange; 50% opacity when disabled. The primary action, as on play buttons.
- **Quiet (`btn-quiet`):** white surface, hairline border, ink text; hover darkens the border to `ink-muted`. Secondary actions.
- **Focus:** 2px accent outline with 2px offset on every `:focus-visible`.

### Cards / Containers
- **Corner Style:** softly rounded (0.375rem).
- **Background:** `surface`; **Border:** 1px `line` ring; **Shadow:** `shadow-sm`.

### Inputs / Fields
- **Style:** `surface` background, `line` border, `ink` text, `ink-muted` placeholder, via the Tailwind forms plugin overridden for the theme.
- **Focus:** the global accent outline.

### Navigation
- Dark header bar (`header`) with white text at 70% rising to full on hover, 44px icon buttons, and an active item marked by a 2px bottom border. Brand name hidden below `md`. Mobile collapses to a stacked menu with `rounded-md` items.

### Player Bar and Waveform (signature)
- A persistent player with a waveform drawn in `wave` grey and accent progress; play controls use the accent pill or circle.

## Do's and Don'ts

### Do:
- **Do** use theme tokens for every colour so both themes work for free.
- **Do** keep the accent for the primary action on a screen.
- **Do** keep touch targets at least 44px on mobile.
- **Do** respect `prefers-reduced-motion`; the base layer already neutralises animation.
- **Do** use glossary terms verbatim in labels (Tune, Set, Track, Performance).

### Don't:
- **Don't** use raw colours (`bg-white`, hex values) or `dark:` pairs.
- **Don't** set text-sized orange with `accent`; use `accent-ink`.
- **Don't** add a second accent colour or decorative gradients.
- **Don't** use heavy shadows; lift stays soft.
