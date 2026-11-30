# Spec Delta

## ADDED Requirements

### Requirement: Album covers are served by the app
The system SHALL store the image of an Album cover and serve it with its content type, and respond 404 Not Found when the Album has no stored cover.

#### Scenario: Serve a stored cover
- **GIVEN** an Album with a stored cover
- **WHEN** a client requests its cover URL
- **THEN** the response is 200 with the image's content type and bytes

#### Scenario: No cover
- **WHEN** a client requests the cover of an Album that has none
- **THEN** the response is 404 Not Found
