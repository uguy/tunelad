## MODIFIED Requirements

### Requirement: Edit and delete own tracks from the UI
The UI track list SHALL offer "Edit" and "Delete" for the tracks the logged-in user may change: their own tracks, or
every track for an administrator. They SHALL be items of a menu opened by one button on the card, "Delete" last and in
the danger colour, instead of always-visible buttons. The menu button SHALL be named after its track, SHALL be
operable by keyboard, and its items SHALL keep the accessible names "edit track {title}" and "delete track {title}".
Anonymous visitors and users who may not change a track SHALL see no such button.

#### Scenario: Controls on own tracks only
- **GIVEN** the track list contains "Knees Up" owned by alice and "Mossy Banks" owned by bob
- **AND** alice, who is not an administrator, is logged in
- **WHEN** alice opens the tracks page
- **THEN** "Knees Up" has an actions menu offering "Edit" and "Delete"
- **AND** "Mossy Banks" has no actions menu

#### Scenario: Administrator sees controls on every track
- **GIVEN** the track list contains tracks owned by alice and by bob
- **AND** an administrator is logged in
- **WHEN** the administrator opens the tracks page
- **THEN** every track has an actions menu offering "Edit" and "Delete"

#### Scenario: No controls for anonymous visitors
- **GIVEN** nobody is logged in
- **WHEN** a visitor opens the tracks page
- **THEN** no track has an actions menu

#### Scenario: Menu order and keyboard
- **GIVEN** alice is logged in and the list shows her track "Knees Up"
- **WHEN** she opens its actions menu with the keyboard
- **THEN** "Edit" is focused first, "Delete" is last and shown in the danger colour
- **AND** Escape closes the menu and returns focus to its button
