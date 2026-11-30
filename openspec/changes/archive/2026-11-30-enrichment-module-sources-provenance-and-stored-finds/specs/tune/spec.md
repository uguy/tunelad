# Spec Delta

## ADDED Requirements

### Requirement: Found composer and Reference transcription fill gaps
The system SHALL set a Tune's author and Reference transcription from a found value only when it is empty, and SHALL NOT replace one an Account provided.

#### Scenario: Empty composer filled
- **GIVEN** a Tune with no author
- **WHEN** enrichment finds its composer
- **THEN** the Tune shows that author

#### Scenario: Declared author kept
- **GIVEN** a Tune whose author an Account set
- **WHEN** enrichment finds a different composer
- **THEN** the author is unchanged
