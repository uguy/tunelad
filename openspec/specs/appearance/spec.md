# appearance Specification

## Purpose
TBD - created by archiving change redesign-ui-favourites-playlists. Update Purpose after archive.

## Requirements

### Requirement: Light and dark themes in one palette
The UI SHALL offer a light theme and a dark theme that share the application's orange accent and charcoal header, and
SHALL apply the active theme to every page and component, including the player bar, forms, cards, waveforms and
error messages. In both themes, text SHALL reach a contrast ratio of at least 4.5:1 against its background (3:1 for
large text and icons), and every interactive element SHALL show a visible focus indicator. Buttons with a text label
SHALL meet 4.5:1 in their resting and hover states, so only icon-only controls and large text sit on the plain
accent colour.

#### Scenario: Dark theme applied everywhere
- **GIVEN** the dark theme is active
- **WHEN** the user visits the home, tracks, upload, login, account, favourites and playlists pages
- **THEN** each page uses the dark surfaces and light text of the dark theme, with no light-theme panel left

#### Scenario: Focus is visible
- **WHEN** the user moves through a page with the keyboard in either theme
- **THEN** the focused element shows a visible focus ring

#### Scenario: Text buttons are readable
- **WHEN** a text button such as Upload, Search or Post is shown in either theme
- **THEN** its label reaches at least 4.5:1 against the button colour
- **AND** hovering it gives a darker, distinct colour that still reaches 4.5:1

### Requirement: System theme by default
The UI SHALL use the theme the operating system or browser asks for (`prefers-color-scheme`) when the user has made
no choice, and SHALL follow a change of that setting while the page is open.

#### Scenario: System prefers dark
- **GIVEN** the user has never chosen a theme and the system prefers a dark colour scheme
- **WHEN** the user opens the application
- **THEN** the dark theme is active

#### Scenario: System prefers light
- **GIVEN** the user has never chosen a theme and the system prefers a light colour scheme
- **WHEN** the user opens the application
- **THEN** the light theme is active

#### Scenario: System setting changes
- **GIVEN** the user has never chosen a theme and the application is open in the light theme
- **WHEN** the system switches to a dark colour scheme
- **THEN** the application switches to the dark theme without a reload

### Requirement: Theme switch
The header SHALL contain a theme switch, reachable on desktop and in the mobile menu, that is a button with an
accessible name stating what it does and a state telling which theme is active. Activating it SHALL switch between
the light and dark themes immediately and remember that choice in the browser, overriding the system setting until
the user chooses "System" again. The switch SHALL offer a way back to following the system.

#### Scenario: Switch to dark
- **GIVEN** the light theme is active
- **WHEN** the user activates the theme switch and picks dark
- **THEN** the dark theme is active immediately

#### Scenario: Choice is remembered
- **GIVEN** the user picked the dark theme while the system prefers light
- **WHEN** the user reloads the application
- **THEN** the dark theme is active

#### Scenario: Back to the system theme
- **GIVEN** the user picked the dark theme while the system prefers light
- **WHEN** the user picks "System" in the theme switch
- **THEN** the light theme is active and the stored choice is cleared

### Requirement: No flash of the wrong theme
The UI SHALL apply the theme before the first paint, so that a user whose theme is dark never sees the light theme
flash while the page loads, and SHALL set the browser's `color-scheme` and `theme-color` to match the active theme.

#### Scenario: Reload in dark theme
- **GIVEN** the dark theme is active
- **WHEN** the page is reloaded
- **THEN** the first rendered frame already uses the dark background

### Requirement: Responsive layout
The UI SHALL be usable from a 360 px wide phone to a wide desktop: navigation collapses into a menu on small screens,
track rows keep their controls reachable with touch-size targets, the player bar never covers page content, and
nothing scrolls horizontally. A Track's title SHALL stay readable on a phone: it wraps over at most two lines instead
of being cut to an ellipsis by the row's controls. Every interactive control of a Track card, of its Comments and of
the footer SHALL have a hit area at least 44 px high on a touch device and at least 24x24 px on a desktop, and the hit
areas of adjacent controls SHALL NOT overlap. Animations SHALL be disabled for users who prefer reduced motion.

#### Scenario: Phone width
- **GIVEN** the viewport is 360 px wide
- **WHEN** the user opens `/tracks`
- **THEN** the page does not scroll horizontally and the navigation is in a menu button

#### Scenario: Track title on a phone
- **GIVEN** the viewport is 390 px wide
- **WHEN** the user opens `/tracks`
- **THEN** each Track's title is shown in full, wrapping over at most two lines
- **AND** the Track's controls are on their own line below the title

#### Scenario: Touch targets on a Track card
- **GIVEN** the viewport is 390 px wide on a touch device
- **WHEN** the user opens `/tracks`
- **THEN** the actions menu, favourite, add to playlist, tag, Comments and More controls of a Track card are each at least 44 px high
- **AND** the hit areas of adjacent controls do not overlap

#### Scenario: Touch targets on a desktop
- **GIVEN** the viewport is 1280 px wide with a mouse
- **WHEN** the user opens `/tracks`
- **THEN** every control of a Track card and of the footer is at least 24x24 px

#### Scenario: Reduced motion
- **GIVEN** the user prefers reduced motion
- **WHEN** the user opens any page
- **THEN** no transition or animation of more than a simple fade runs

### Requirement: Collections navigation
The tracks page SHALL link to the user's collections: Favourites and Playlists, and nothing else, as a segmented
control whose segments are visibly bounded at rest (not plain text) and keep their labels at 4.5:1 contrast. A segment
for the page being shown SHALL be marked as current (`aria-current="page"`) and styled apart from the others. The
Upload action (or the log-in link for an anonymous user) SHALL sit on the same row as the page title, vertically
centred on it. The search field SHALL be quieter than the Track cards: no full pill shape, with the same behaviour as
before. Colours SHALL come from theme tokens. The application SHALL have no Albums page: `/tracks/albums` is an unknown
page.

#### Scenario: Collection links
- **WHEN** the user opens `/tracks`
- **THEN** the collections navigation links to `/tracks/favourites` and `/tracks/playlists`
- **AND** each link is a visibly bounded segment
- **AND** it has no Albums link

#### Scenario: Current collection
- **GIVEN** the collection segments are shown for a page that is one of the collections
- **THEN** that segment has `aria-current="page"` and the other does not

#### Scenario: Upload next to the title
- **GIVEN** a logged-in user
- **WHEN** the user opens `/tracks` on a wide viewport
- **THEN** the Upload link is on the same row as the title "Tracks", vertically centred on it

#### Scenario: Header on a phone
- **GIVEN** the viewport is 360 px wide
- **WHEN** the user opens `/tracks`
- **THEN** the title, Upload and the collection segments fit without horizontal scrolling

#### Scenario: Albums page is gone
- **WHEN** the user opens `/tracks/albums`
- **THEN** the application shows its not-found page

### Requirement: Card elements stay distinguishable from their surface
In both themes, a Track card's waveform, tag chips and nested blocks (comments and the comment field) SHALL stand out
from the card surface: the waveform's resting colour and its reflection SHALL be clearly visible and reach at least
4.5:1 against the card surface, tag chips SHALL be filled with a tone distinct from the card surface and keep their text
at 4.5:1, and nested blocks SHALL be set apart by a tinted fill distinct from the card surface rather than by another
bordered box. Colours SHALL come from theme tokens, and every new token pair SHALL be covered by the palette test.

#### Scenario: Waveform in the dark theme
- **GIVEN** the dark theme is active and a Track card shows a waveform that has not been played
- **THEN** its bars and their reflection are clearly visible against the card surface

#### Scenario: Tag chips in both themes
- **GIVEN** a Track with tags
- **WHEN** the card is shown in the light or the dark theme
- **THEN** each tag chip is visibly filled against the card surface and its text stays readable

#### Scenario: Comments are nested by tint
- **GIVEN** a Track card with its comments open
- **THEN** each comment and the comment field use the nested tint, not a second hairline-bordered box on the card surface

### Requirement: Accent text uses the accent ink colour

Text in the accent hue, such as links, SHALL use the accent ink colour, which reaches a contrast ratio of at least 4.5:1 against the surface in both themes. The plain accent colour SHALL be reserved for fills, icons and large text.

#### Scenario: Tune link in an expanded Track
- **WHEN** a Track is expanded in the track list and a Performance links to its Tune
- **THEN** the Tune link text uses the accent ink colour
- **AND** it reaches 4.5:1 against the surface in the light and the dark theme
