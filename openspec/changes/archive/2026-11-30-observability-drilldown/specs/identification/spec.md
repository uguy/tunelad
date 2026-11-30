## ADDED Requirements

### Requirement: The analysis service continues the request's trace
The system SHALL send the W3C `traceparent` header of the current trace to the analysis service, so that the spans of the analysis service belong to the trace of the request that asked for Identification, including a re-run that continues in the background after the response.

#### Scenario: Re-run Identification
- **WHEN** an Account asks to run Identification again for a Track and the request carries a `traceparent`
- **THEN** the call to the analysis service carries a `traceparent` with the same trace id
