## ADDED Requirements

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
