## ADDED Requirements

### Requirement: Identification works with several analysis services
The analysis service MAY run as several replicas behind one name. Each analysis request SHALL go to one replica that reports itself healthy, and consecutive requests SHALL be spread over the healthy replicas.

#### Scenario: Uploads spread over replicas
- **WHEN** three replicas are healthy and several Tracks are uploaded
- **THEN** their analyses are handled by all three replicas, each analysis by exactly one

#### Scenario: Unhealthy replica skipped
- **WHEN** a replica does not answer `200` on its health endpoint (still loading its tune index, or down)
- **THEN** no analysis is sent to it, and the other replicas serve the requests

#### Scenario: Replica joins later
- **WHEN** a replica is added while the application runs
- **THEN** it receives analyses once it is healthy, without restarting the application

#### Scenario: No healthy replica
- **WHEN** no replica is healthy
- **THEN** the analysis fails like any unavailable analysis service ("Service down"): Performances stay pending and a re-run is possible
