--liquibase formatted sql

--changeset tunelad:media-audio
-- Audio is kept in chunks, one row each, so that a byte range reads only the chunks that cover it.
-- file_key is the key chosen by the caller (the track id): no foreign key to the track module.
CREATE TABLE media_files
(
    file_key     TEXT   NOT NULL,
    length       BIGINT NOT NULL,
    chunk_size   INT    NOT NULL,
    content_type TEXT   NOT NULL,
    PRIMARY KEY (file_key)
);

CREATE TABLE media_chunks
(
    file_key TEXT  NOT NULL REFERENCES media_files (file_key) ON DELETE CASCADE,
    n        INT   NOT NULL,
    data     BYTEA NOT NULL,
    PRIMARY KEY (file_key, n)
);

CREATE TABLE media_waveforms
(
    file_key    TEXT                     NOT NULL REFERENCES media_files (file_key) ON DELETE CASCADE,
    status      TEXT                     NOT NULL CHECK (status IN ('PENDING', 'READY', 'FAILED')),
    peaks       DOUBLE PRECISION[]       NOT NULL DEFAULT '{}',
    computed_at TIMESTAMP WITH TIME ZONE,
    PRIMARY KEY (file_key)
);

--changeset tunelad:media-renditions
-- Audio a browser cannot play (wma) gets an AAC rendition, stored as a media_files row under "<file_key>:play".
-- This table holds its state, keyed by the original's key; audio with no row here needs no rendition and is ready.
CREATE TABLE media_renditions
(
    file_key    TEXT                     NOT NULL REFERENCES media_files (file_key) ON DELETE CASCADE,
    status      TEXT                     NOT NULL CHECK (status IN ('PENDING', 'READY', 'FAILED')),
    computed_at TIMESTAMP WITH TIME ZONE,
    PRIMARY KEY (file_key)
);
--rollback DROP TABLE media_renditions;

--changeset tunelad:media-covers
-- An Album's cover image, copied from the source that found it. cover_key is the Album's id: no foreign key to the track module.
CREATE TABLE media_covers
(
    cover_key    TEXT  NOT NULL,
    content_type TEXT  NOT NULL,
    data         BYTEA NOT NULL,
    PRIMARY KEY (cover_key)
);
--rollback DROP TABLE media_covers;

--changeset tunelad:media-waveform-duration
-- The length of the audio in whole seconds, measured while its waveform is decoded; null until then and for audio that
-- cannot be decoded. The backfill computes again the READY waveforms that have none.
ALTER TABLE media_waveforms
    ADD COLUMN duration_seconds INT;
--rollback ALTER TABLE media_waveforms DROP COLUMN duration_seconds;
