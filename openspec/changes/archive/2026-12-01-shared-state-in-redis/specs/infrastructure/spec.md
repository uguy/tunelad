## ADDED Requirements

### Requirement: The application scales behind the front door
The compose stack SHALL let the application run as several replicas behind Traefik, which balances requests between
them round-robin without sticky sessions.

#### Scenario: Scaled application
- **WHEN** the stack runs with `--scale app=2` and alice logs in
- **THEN** she stays logged in whichever replica serves each request
- **AND** a live event raised on one replica reaches a client connected to the other

### Requirement: Valkey and the application's exchanges with it are monitored
The application's commands to Valkey (session reads and writes, live publishing and subscribing) SHALL be traced as
client spans naming Valkey as the callee, Valkey's own metrics SHALL be collected through the OpenTelemetry collector,
and the Grafana dashboards SHALL show both.

#### Scenario: Valkey on the service map
- **WHEN** alice logs in and a live event is published
- **THEN** the _Services_ dashboard's service map shows an edge from `tunelad` to `valkey`

#### Scenario: Valkey metrics
- **WHEN** the stack runs
- **THEN** the _Services_ dashboard shows Valkey's connected clients, commands per second, memory use and the number of stored sessions
- **AND** the _Live_ dashboard shows the publish rate and failures against Valkey instead of NATS

#### Scenario: A live event across replicas in the trace
- **GIVEN** two replicas of the application
- **WHEN** an event raised on one replica is delivered to a client of the other
- **THEN** the delivery on the second replica is a span of the same trace as the publishing one
