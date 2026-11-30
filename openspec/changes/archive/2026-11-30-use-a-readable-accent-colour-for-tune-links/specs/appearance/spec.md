## ADDED Requirements

### Requirement: Accent text uses the accent ink colour

Text in the accent hue, such as links, SHALL use the accent ink colour, which reaches a contrast ratio of at least 4.5:1 against the surface in both themes. The plain accent colour SHALL be reserved for fills, icons and large text.

#### Scenario: Tune link in an expanded Track
- **WHEN** a Track is expanded in the track list and a Performance links to its Tune
- **THEN** the Tune link text uses the accent ink colour
- **AND** it reaches 4.5:1 against the surface in the light and the dark theme
