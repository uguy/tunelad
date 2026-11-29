## MODIFIED Requirements

### Requirement: Responsive layout
The UI SHALL be usable from a 360 px wide phone to a wide desktop: navigation collapses into a menu on small screens,
track rows keep their controls reachable with touch-size targets, the player bar never covers page content, and
nothing scrolls horizontally. A Track's title SHALL stay readable on a phone: it wraps over at most two lines instead
of being cut to an ellipsis by the row's controls. Animations SHALL be disabled for users who prefer reduced motion.

#### Scenario: Phone width
- **GIVEN** the viewport is 360 px wide
- **WHEN** the user opens `/tracks`
- **THEN** the page does not scroll horizontally and the navigation is in a menu button

#### Scenario: Track title on a phone
- **GIVEN** the viewport is 390 px wide
- **WHEN** the user opens `/tracks`
- **THEN** each Track's title is shown in full, wrapping over at most two lines
- **AND** the Track's controls are on their own line below the title

#### Scenario: Reduced motion
- **GIVEN** the user prefers reduced motion
- **WHEN** the user opens any page
- **THEN** no transition or animation of more than a simple fade runs
