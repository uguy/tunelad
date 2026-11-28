## MODIFIED Requirements

### Requirement: Sets in the UI
The UI SHALL offer a Sets page listing Sets with their Tunes in order, each Tune linking to its Tune page, a Set page listing its Tunes in order with links to the Tune pages,
and a builder where an authenticated Account searches Tunes, adds them to the list, moves them up or down with buttons, removes them, and
creates the Set. When the Set already existed the UI SHALL go to it and say so. The builder SHALL be operable with the keyboard, announce
list changes to assistive technology, and use the theme tokens.

#### Scenario: Build a Set
- **GIVEN** alice is on the builder
- **WHEN** she adds "The Kesh" then "Cooley's", moves "Cooley's" up, and creates the Set
- **THEN** she lands on the page of the Set listing "Cooley's" then "The Kesh"

#### Scenario: The Set already existed
- **GIVEN** the Set alice builds exists already
- **WHEN** she creates it
- **THEN** she lands on that Set's page and a message says it already existed

#### Scenario: Follow a Tune from the Sets page
- **GIVEN** the Sets page lists the Set (Cooley's, The Kesh)
- **WHEN** a visitor follows the "The Kesh" link
- **THEN** the browser goes to the page of that Tune
