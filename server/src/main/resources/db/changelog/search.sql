--liquibase formatted sql

--changeset tunelad:search-tracks
-- The search read model, filled from track events: its id is the track's id, with no foreign key to the track module.
-- Title words weigh more than description words.
CREATE TABLE search_tracks
(
    id                 TEXT NOT NULL,
    title              TEXT,
    description        TEXT,
    artist             TEXT,
    album              TEXT,
    format             TEXT,
    owner_id           TEXT,
    owner_display_name TEXT,
    search_vector      TSVECTOR GENERATED ALWAYS AS (
        setweight(to_tsvector('english', coalesce(title, '')), 'A') ||
        setweight(to_tsvector('english', coalesce(description, '')), 'B')) STORED,
    PRIMARY KEY (id)
);
CREATE INDEX search_tracks_search_vector_idx ON search_tracks USING gin (search_vector);

--changeset tunelad:search-albums-and-catalogue-tracks
-- Albums are searchable by title and Artist; a Catalogue Track is a search track flagged `catalogue` with its Album.
ALTER TABLE search_tracks
    ADD COLUMN catalogue      BOOLEAN NOT NULL DEFAULT false,
    ADD COLUMN album_id       TEXT,
    ADD COLUMN album_position INT;

CREATE TABLE search_albums
(
    id            TEXT NOT NULL,
    title         TEXT NOT NULL,
    artist        TEXT,
    cover_url     TEXT,
    release_date  DATE,
    search_vector TSVECTOR GENERATED ALWAYS AS (
        setweight(to_tsvector('english', coalesce(title, '')), 'A') ||
        setweight(to_tsvector('english', coalesce(artist, '')), 'B')) STORED,
    PRIMARY KEY (id)
);
CREATE INDEX search_albums_search_vector_idx ON search_albums USING gin (search_vector);
--rollback DROP TABLE search_albums;
--rollback ALTER TABLE search_tracks DROP COLUMN album_position, DROP COLUMN album_id, DROP COLUMN catalogue;

--changeset tunelad:search-tracks-created-at
-- When the track was created, to list every track newest first when the query is blank. Copied from the track event
-- when a track is indexed; rows that exist already take it from their track (a one-off read of a value, no link
-- between the tables), and any other gets the time it was indexed.
ALTER TABLE search_tracks
    ADD COLUMN created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT clock_timestamp();
UPDATE search_tracks s
SET created_at = t.created_at
FROM track_tracks t
WHERE t.id = s.id;
CREATE INDEX search_tracks_created_idx ON search_tracks (created_at DESC, id DESC);
--rollback DROP INDEX search_tracks_created_idx;
--rollback ALTER TABLE search_tracks DROP COLUMN created_at;

--changeset tunelad:search-albums-title-idx
-- The list of every album (blank query) pages by (lower(title), id).
CREATE INDEX search_albums_title_idx ON search_albums (lower(title), id);
--rollback DROP INDEX search_albums_title_idx;

--changeset tunelad:search-tracks-artist-id
-- The Artist's id, so a search result links to the Artist page. Rows that exist already take it from their track (a
-- one-off read of a value, no link between the tables).
ALTER TABLE search_tracks
    ADD COLUMN artist_id TEXT;
UPDATE search_tracks s
SET artist_id = t.artist_id
FROM track_tracks t
WHERE t.id = s.id;
--rollback ALTER TABLE search_tracks DROP COLUMN artist_id;

--changeset tunelad:search-albums-artist-id
-- The Artist's id, so that a renamed Artist's copies of its name can be found and replaced. Rows that exist already take
-- it from their Album (a one-off read of a value, no link between the tables).
ALTER TABLE search_albums
    ADD COLUMN artist_id TEXT;
UPDATE search_albums s
SET artist_id = a.artist_id
FROM track_albums a
WHERE a.id = s.id;
CREATE INDEX search_albums_artist_idx ON search_albums (artist_id);
CREATE INDEX search_tracks_artist_idx ON search_tracks (artist_id);
--rollback DROP INDEX search_tracks_artist_idx;
--rollback DROP INDEX search_albums_artist_idx;
--rollback ALTER TABLE search_albums DROP COLUMN artist_id;
