--liquibase formatted sql

--changeset tunelad:track-tracks
-- owner_id refers to an account of the account module by value: no foreign key across modules
CREATE TABLE track_tracks
(
    id                 TEXT   NOT NULL,
    version            INT    NOT NULL,
    title              TEXT,
    description        TEXT,
    artist_name        TEXT,
    album              TEXT,
    art_url            TEXT,
    format             TEXT,
    owner_id           TEXT,
    owner_display_name TEXT,
    tags               TEXT[] NOT NULL DEFAULT '{}',
    PRIMARY KEY (id)
);
CREATE INDEX track_tracks_tags_idx ON track_tracks USING gin (tags);

--changeset tunelad:track-artists
-- An Artist is shared by the tracks naming it, matched ignoring case and surrounding whitespace.
CREATE TABLE track_artists
(
    id   TEXT NOT NULL,
    name TEXT NOT NULL,
    PRIMARY KEY (id)
);
CREATE UNIQUE INDEX track_artists_name_idx ON track_artists (lower(name));

INSERT INTO track_artists (id, name)
SELECT gen_random_uuid()::text, trimmed
FROM (SELECT DISTINCT ON (lower(trimmed)) trimmed
      FROM (SELECT trim(artist_name) AS trimmed FROM track_tracks) names
      WHERE trimmed <> ''
      ORDER BY lower(trimmed), trimmed) distinct_names;

ALTER TABLE track_tracks
    ADD COLUMN artist_id TEXT REFERENCES track_artists (id);
UPDATE track_tracks
SET artist_id = (SELECT a.id FROM track_artists a WHERE lower(a.name) = lower(trim(track_tracks.artist_name)));
ALTER TABLE track_tracks
    DROP COLUMN artist_name;
--rollback ALTER TABLE track_tracks ADD COLUMN artist_name TEXT;
--rollback UPDATE track_tracks SET artist_name = (SELECT a.name FROM track_artists a WHERE a.id = track_tracks.artist_id);
--rollback ALTER TABLE track_tracks DROP COLUMN artist_id;
--rollback DROP TABLE track_artists;

--changeset tunelad:track-performances
-- A Track records one Set; set_id and tune_id refer to the set and tune modules by value: no foreign key across modules.
-- Tracks stored before Sets existed keep a null set_id and have no Performances.
ALTER TABLE track_tracks
    ADD COLUMN set_id TEXT;

CREATE TABLE track_performances
(
    track_id             TEXT           NOT NULL REFERENCES track_tracks (id) ON DELETE CASCADE,
    position             INTEGER        NOT NULL,
    tune_id              TEXT           NOT NULL,
    start_offset_seconds NUMERIC(9, 3)  NOT NULL DEFAULT 0,
    key                  TEXT,
    notes                TEXT,
    PRIMARY KEY (track_id, position)
);
CREATE INDEX track_performances_tune_idx ON track_performances (tune_id);
--rollback DROP TABLE track_performances;
--rollback ALTER TABLE track_tracks DROP COLUMN set_id;

--changeset tunelad:track-performance-transcription
-- The Transcription of a Performance: ABC notation, null until an Account writes one.
ALTER TABLE track_performances
    ADD COLUMN abc TEXT;
--rollback ALTER TABLE track_performances DROP COLUMN abc;

--changeset tunelad:track-performance-identification
-- The Identification state of a Performance: 'pending' (nothing proposed), 'identified' (proposed from the audio) or
-- 'corrected' (edited by an Account). Performances stored before Identification existed count as corrected.
ALTER TABLE track_performances
    ADD COLUMN identification TEXT NOT NULL DEFAULT 'corrected'
        CONSTRAINT track_performances_identification_check CHECK (identification IN ('pending', 'identified', 'corrected'));
--rollback ALTER TABLE track_performances DROP COLUMN identification;

--changeset tunelad:track-performance-nothing-found
-- A fourth Identification state: an analysis finished without hearing the Performance's Tune.
ALTER TABLE track_performances DROP CONSTRAINT track_performances_identification_check;
ALTER TABLE track_performances
    ADD CONSTRAINT track_performances_identification_check
        CHECK (identification IN ('pending', 'identified', 'nothing_found', 'corrected'));
--rollback UPDATE track_performances SET identification = 'pending' WHERE identification = 'nothing_found';
--rollback ALTER TABLE track_performances DROP CONSTRAINT track_performances_identification_check;
--rollback ALTER TABLE track_performances ADD CONSTRAINT track_performances_identification_check CHECK (identification IN ('pending', 'identified', 'corrected'));

--changeset tunelad:track-provided-fields
-- The text fields an Account provided (at upload or by an edit): tags read from the audio never replace them.
-- Tracks stored before tags were read count as provided.
ALTER TABLE track_tracks
    ADD COLUMN provided_text_fields TEXT[] NOT NULL DEFAULT '{}';
UPDATE track_tracks SET provided_text_fields = ARRAY['title', 'description', 'artist', 'album'];
--rollback ALTER TABLE track_tracks DROP COLUMN provided_text_fields;

--changeset tunelad:track-artist-kinds
-- An Artist is a musician, a band, or unclassified (null). A band has musicians as members.
ALTER TABLE track_artists
    ADD COLUMN kind TEXT CHECK (kind IN ('musician', 'band'));

CREATE TABLE track_band_members
(
    band_id     TEXT NOT NULL REFERENCES track_artists (id) ON DELETE CASCADE,
    musician_id TEXT NOT NULL REFERENCES track_artists (id) ON DELETE CASCADE,
    PRIMARY KEY (band_id, musician_id)
);
CREATE INDEX track_band_members_musician_idx ON track_band_members (musician_id);
--rollback DROP TABLE track_band_members;
--rollback ALTER TABLE track_artists DROP COLUMN kind;

--changeset tunelad:track-albums
-- An Album is a release by one Artist. A Catalogue Track is a Track with no audio yet (catalogue = true, format null)
-- that holds a place (album_position) on an Album. A Performance may be unresolved: no tune_id, only the listed name.
CREATE TABLE track_albums
(
    id           TEXT NOT NULL,
    version      INT  NOT NULL,
    title        TEXT NOT NULL,
    artist_id    TEXT NOT NULL REFERENCES track_artists (id),
    cover_url    TEXT,
    release_date DATE,
    PRIMARY KEY (id)
);
CREATE INDEX track_albums_artist_idx ON track_albums (artist_id);

ALTER TABLE track_tracks
    ADD COLUMN album_id       TEXT REFERENCES track_albums (id),
    ADD COLUMN album_position INT,
    ADD COLUMN catalogue      BOOLEAN NOT NULL DEFAULT FALSE;
CREATE UNIQUE INDEX track_tracks_album_position_idx ON track_tracks (album_id, album_position)
    WHERE album_id IS NOT NULL AND album_position IS NOT NULL;

ALTER TABLE track_performances
    ALTER COLUMN tune_id DROP NOT NULL,
    ADD COLUMN listed_name TEXT;
--rollback DELETE FROM track_performances WHERE tune_id IS NULL;
--rollback ALTER TABLE track_performances DROP COLUMN listed_name;
--rollback ALTER TABLE track_performances ALTER COLUMN tune_id SET NOT NULL;
--rollback DROP INDEX track_tracks_album_position_idx;
--rollback DELETE FROM track_tracks WHERE catalogue;
--rollback ALTER TABLE track_tracks DROP COLUMN catalogue, DROP COLUMN album_position, DROP COLUMN album_id;
--rollback DROP TABLE track_albums;

--changeset tunelad:track-created-at
-- When the track was created, to list the newest first. Tracks that exist already all get the time of this migration
-- (there is no better information), ordered by id. clock_timestamp() rather than now(), so that two tracks created in
-- one transaction still have an order.
ALTER TABLE track_tracks
    ADD COLUMN created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT clock_timestamp();
CREATE INDEX track_tracks_created_idx ON track_tracks (created_at DESC, id DESC);
--rollback DROP INDEX track_tracks_created_idx;
--rollback ALTER TABLE track_tracks DROP COLUMN created_at;

--changeset tunelad:track-albums-title-idx
-- The list of Albums pages by (title, id).
CREATE INDEX track_albums_title_idx ON track_albums (title, id);
--rollback DROP INDEX track_albums_title_idx;

--changeset tunelad:track-content-hash
-- The SHA-256 (hex) of a Track's audio, to refuse the same audio twice; null for a Track with no audio, and for audio
-- stored before it was computed. Indexed, not unique: a duplicate an Account confirmed is stored.
-- session_recording is declared by an Account at upload, never inferred. album_hint is the title suggested by the
-- folder of the file, kept until the tags have been read.
ALTER TABLE track_tracks
    ADD COLUMN content_hash       TEXT,
    ADD COLUMN session_recording  BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN album_hint         TEXT;
CREATE INDEX track_tracks_content_hash_idx ON track_tracks (content_hash);
--rollback DROP INDEX track_tracks_content_hash_idx;
--rollback ALTER TABLE track_tracks DROP COLUMN album_hint, DROP COLUMN session_recording, DROP COLUMN content_hash;

--changeset tunelad:track-albums-best-effort
-- A Track's Artist and Album title are stored as best effort: an Album may have no Artist, and is found by (Artist or
-- none, title ignoring case and surrounding whitespace). Albums that differ only by case or whitespace are merged first
-- (the lowest id stays, the Tracks move to it), so the unique index can be created. Then every Track that has an album
-- title but no Album (and is neither a Session recording nor a Catalogue Track) is put on an Album, created when absent.
ALTER TABLE track_albums ALTER COLUMN artist_id DROP NOT NULL;

UPDATE track_tracks t
SET album_id = keep.id
FROM track_albums a
         JOIN (SELECT min(id) AS id, coalesce(artist_id, '') AS artist_key, lower(btrim(title)) AS title_key
               FROM track_albums GROUP BY coalesce(artist_id, ''), lower(btrim(title))) keep
              ON keep.artist_key = coalesce(a.artist_id, '') AND keep.title_key = lower(btrim(a.title))
WHERE t.album_id = a.id AND a.id <> keep.id;
DELETE FROM track_albums a
WHERE EXISTS (SELECT 1 FROM track_albums b
              WHERE coalesce(b.artist_id, '') = coalesce(a.artist_id, '')
                AND lower(btrim(b.title)) = lower(btrim(a.title)) AND b.id < a.id);

CREATE UNIQUE INDEX track_albums_artist_title_idx ON track_albums (coalesce(artist_id, ''), lower(btrim(title)));

INSERT INTO track_albums (id, version, title, artist_id)
SELECT gen_random_uuid()::text, 1, min(btrim(t.album)), t.artist_id
FROM track_tracks t
WHERE t.album_id IS NULL AND NOT t.catalogue AND NOT t.session_recording AND btrim(coalesce(t.album, '')) <> ''
GROUP BY t.artist_id, lower(btrim(t.album))
ON CONFLICT DO NOTHING;

UPDATE track_tracks t
SET album_id = a.id
FROM track_albums a
WHERE t.album_id IS NULL AND NOT t.catalogue AND NOT t.session_recording AND btrim(coalesce(t.album, '')) <> ''
  AND coalesce(a.artist_id, '') = coalesce(t.artist_id, '') AND lower(btrim(a.title)) = lower(btrim(t.album));
--rollback UPDATE track_tracks SET album_id = NULL WHERE album_position IS NULL AND album_id IN (SELECT id FROM track_albums WHERE artist_id IS NULL);
--rollback DELETE FROM track_albums WHERE artist_id IS NULL;
--rollback DROP INDEX track_albums_artist_title_idx;
--rollback ALTER TABLE track_albums ALTER COLUMN artist_id SET NOT NULL;

--changeset tunelad:track-provenance
-- Provenance of the values enrichment may find: the id of the source that found the value ('thesession'), or null when
-- an Account set it (declared). Rows that exist already were all set by Accounts, so they stay null.
ALTER TABLE track_albums
    ADD COLUMN cover_source        TEXT,
    ADD COLUMN release_date_source TEXT;
ALTER TABLE track_artists
    ADD COLUMN kind_source TEXT;
ALTER TABLE track_band_members
    ADD COLUMN source TEXT;
--rollback ALTER TABLE track_band_members DROP COLUMN source;
--rollback ALTER TABLE track_artists DROP COLUMN kind_source;
--rollback ALTER TABLE track_albums DROP COLUMN release_date_source, DROP COLUMN cover_source;

--changeset tunelad:track-artist-details
-- Optional details of an Artist, a description of an Album and the years of a Band member. detail_sources maps a detail
-- (origin, activeSince, instruments, bio, website, photo) to its source: 'declared' for an Account, else the id of the
-- source that found it; a photo exists exactly when the map has a 'photo' entry. An Album's description_source is null
-- for a declared description, like the other Album sources. Instruments are unique per Artist ignoring case.
ALTER TABLE track_artists
    ADD COLUMN origin         TEXT,
    ADD COLUMN active_since   INT,
    ADD COLUMN bio            TEXT,
    ADD COLUMN website        TEXT,
    ADD COLUMN detail_sources JSONB NOT NULL DEFAULT '{}'::jsonb;
ALTER TABLE track_albums
    ADD COLUMN description        TEXT,
    ADD COLUMN description_source TEXT;
ALTER TABLE track_band_members
    ADD COLUMN member_from  INT,
    ADD COLUMN member_until INT;
CREATE TABLE track_artist_instruments
(
    artist_id TEXT NOT NULL REFERENCES track_artists (id) ON DELETE CASCADE,
    name      TEXT NOT NULL,
    PRIMARY KEY (artist_id, name)
);
CREATE UNIQUE INDEX track_artist_instruments_name_idx ON track_artist_instruments (artist_id, lower(name));
--rollback DROP TABLE track_artist_instruments;
--rollback ALTER TABLE track_band_members DROP COLUMN member_until, DROP COLUMN member_from;
--rollback ALTER TABLE track_albums DROP COLUMN description_source, DROP COLUMN description;
--rollback ALTER TABLE track_artists DROP COLUMN detail_sources, DROP COLUMN website, DROP COLUMN bio, DROP COLUMN active_since, DROP COLUMN origin;

--changeset tunelad:track-artist-bio-url
-- Where the short bio of an Artist comes from (the Wikipedia article it is an extract of); null for any other bio.
ALTER TABLE track_artists
    ADD COLUMN bio_url TEXT;
--rollback ALTER TABLE track_artists DROP COLUMN bio_url;

--changeset tunelad:track-identification-failed
-- Whether the last Identification of a Track could not be done (the analysis service was unreachable, timed out or
-- answered with an error). Set by Identification, cleared when a re-run starts; an analysis that heard nothing is not a
-- failure. Its Performances keep their own states.
ALTER TABLE track_tracks
    ADD COLUMN identification_failed BOOLEAN NOT NULL DEFAULT FALSE;
--rollback ALTER TABLE track_tracks DROP COLUMN identification_failed;
