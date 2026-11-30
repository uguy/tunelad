## MODIFIED Requirements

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
