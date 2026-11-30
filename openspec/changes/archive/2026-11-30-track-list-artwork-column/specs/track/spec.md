## ADDED Requirements

### Requirement: Track card layout
The UI track card SHALL give its content the full width of the card in every state: no column beside the content
SHALL stay empty when the card is expanded. The generated artwork of a Track SHALL be a square of at most 64px in the
header row of the card, next to the play button, from 640px up; under 640px it SHALL be left out so the title keeps
the room. Toggling "More"/"Less" SHALL NOT move the
header row horizontally.

#### Scenario: Details use the full width
- **GIVEN** a Track card opened with "More"
- **THEN** the Performances list and the comments start at the left padding edge of the card, not indented by an artwork column

#### Scenario: Small artwork in the header
- **GIVEN** the track list on a desktop screen
- **THEN** each card shows its artwork as a square of at most 64px in the header row
- **AND** the title starts right after the play button and the artwork, not 160px from the card edge

#### Scenario: Phone
- **GIVEN** the track list on a 375px wide screen
- **THEN** the cards show no artwork, and their details still use the full card width

#### Scenario: No layout jump
- **WHEN** the user opens then closes "More" on a card
- **THEN** the left position of the card's title is the same before and after
