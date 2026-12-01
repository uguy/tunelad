## ADDED Requirements

### Requirement: A login is shared by every application instance
The system SHALL keep browser sessions in a store shared by all running instances of the application, so that a login
made through one instance is honoured by any other. Sessions SHALL be stored as JSON, never as serialized Java objects.

#### Scenario: Request served by another instance
- **GIVEN** two instances of the application run behind a round-robin load balancer
- **AND** alice logged in through the first instance
- **WHEN** her next request is served by the second instance
- **THEN** `GET /api/me` returns alice's account

#### Scenario: Logout on one instance
- **GIVEN** alice logged in
- **WHEN** she logs out through one instance
- **THEN** her next request through the other instance is anonymous

#### Scenario: CSRF token across instances
- **GIVEN** alice's browser holds the CSRF cookie issued by the first instance
- **WHEN** it sends a state-changing request that the second instance serves, with that token
- **THEN** the request is accepted
