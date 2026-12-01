--liquibase formatted sql

--changeset tunelad:enrichment-attempts
-- The last automatic search for an Album, an Artist or a Tune: what it was searched by (a hash of its identifying input) and when.
-- entity_id refers to the track and tune modules by value: no foreign key across modules. The primary key is what makes a
-- claim atomic: two events for one entity and input meet on the same row.
CREATE TABLE enrichment_attempts
(
    kind         TEXT                     NOT NULL,
    entity_id    TEXT                     NOT NULL,
    input_hash   TEXT                     NOT NULL,
    attempted_at TIMESTAMP WITH TIME ZONE NOT NULL,
    PRIMARY KEY (kind, entity_id)
);
--rollback DROP TABLE enrichment_attempts;
