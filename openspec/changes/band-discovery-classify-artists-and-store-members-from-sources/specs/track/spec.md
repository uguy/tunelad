## ADDED Requirements

### Requirement: Declared Bands can be found by normalised name
The system SHALL let other modules look up the Bands that an Account declared (not found by a source) whose name equals a given name ignoring case, surrounding whitespace, punctuation and a leading "The", answering each with its members. It SHALL answer nothing for an Artist that is a Musician, unclassified or found by a source.

#### Scenario: Found ignoring a leading "The"
- **GIVEN** a Band "The Bothy Band" whose kind an Account declared
- **WHEN** the declared Bands named "Bothy Band" are looked up
- **THEN** "The Bothy Band" is answered with its members

#### Scenario: A found Band is not declared
- **GIVEN** a Band whose kind a source found
- **WHEN** declared Bands of that name are looked up
- **THEN** nothing is answered
