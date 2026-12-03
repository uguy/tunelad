# Spec Delta

## MODIFIED Requirements

### Requirement: The analysis service can fail
If the analysis service is unreachable, times out or answers with an error, Identification SHALL end without failing the Track, leave the Performances unchanged and allow a re-run. The Track SHALL then be marked as failed (`identificationFailed` true on the Track resource), announced like any change of the Track so that open pages show it, and SHALL NOT be analysed again until an Account asks for a re-run. An analysis that finishes without hearing a Tune is not a failure. A re-run SHALL clear the failure before its response (announced the same way), and its own result replaces it: a run that fails again marks the Track failed again. When the service answers with an error status, the failure reported in the application's log SHALL include that status and the error message the service gave, shortened if very long; when the service gave none, the status alone.

#### Scenario: Service down
- **GIVEN** the analysis service is unreachable
- **WHEN** Identification runs
- **THEN** the Track's Performances are unchanged, still `pending` (not `nothing_found`), and a re-run is possible
- **AND** the Track has `identificationFailed` true and a `performance.changed` live event announces it

#### Scenario: A failure is not retried on its own
- **GIVEN** a Track whose Identification failed
- **WHEN** no Account asks for a re-run
- **THEN** the analysis service is not asked again for that Track

#### Scenario: Re-run after a failure
- **GIVEN** a Track whose Identification failed, and the analysis service is back
- **WHEN** its Owner asks for a re-run
- **THEN** the response is 202 and the Track already has `identificationFailed` false
- **AND** the analysis runs again and its proposals are applied

#### Scenario: Nothing found is not a failure
- **GIVEN** the analysis service answers and hears none of the Track's Tunes
- **WHEN** Identification finishes
- **THEN** the Performances are `nothing_found` and the Track has `identificationFailed` false

#### Scenario: Service rejects the request
- **GIVEN** the analysis service answers 400 with the error message "The request body is the audio."
- **WHEN** Identification runs
- **THEN** the Track's Performances are unchanged, the Track is marked failed and a re-run is possible
- **AND** the reported failure mentions the status 400 and "The request body is the audio."

#### Scenario: Error without a message
- **GIVEN** the analysis service answers 503 with an empty body
- **WHEN** Identification runs
- **THEN** the reported failure mentions the status 503 and nothing else is required of it

#### Scenario: A very long error message
- **GIVEN** the analysis service answers 500 with a message of several thousand characters
- **WHEN** Identification runs
- **THEN** the reported failure includes only the beginning of that message

### Requirement: The analysis service can fail without a Set
If the analysis service is unreachable, times out or answers with an error for a Track without a Set, Identification SHALL end without failing the Track and leave its Set and Performances as they were, mark the Track as failed like a Track with a Set, and allow a re-run.

#### Scenario: Service down
- **GIVEN** the analysis service is down
- **WHEN** a Track without a Set is uploaded
- **THEN** the upload succeeds, the Track has no Set and has `identificationFailed` true, and a later re-run can still give it one
