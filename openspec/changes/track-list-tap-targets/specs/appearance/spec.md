## MODIFIED Requirements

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
