package org.tunelad.track.internal.db;

import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import io.r2dbc.spi.Readable;
import org.tunelad.track.ArtistKind;
import org.tunelad.track.internal.Artist;
import org.tunelad.track.internal.ArtistQuery;
import org.tunelad.track.internal.ArtistRow;
import org.tunelad.track.internal.ArtistCounts;
import org.tunelad.track.internal.ArtistDetails;
import org.tunelad.track.internal.Artists;
import org.tunelad.track.internal.Membership;
import tools.jackson.databind.json.JsonMapper;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Component
class DbArtists implements Artists {

    private static final String COLUMNS = columns("track_artists");

    /** The detail keys of {@code detail_sources} an Account sets together, with the column holding the value. */
    private static final Map<String, String> DETAIL_COLUMNS = Map.of(
            "origin", "origin", "activeSince", "active_since", "bio", "bio", "website", "website");

    private final DatabaseClient client;

    private final JsonMapper json;

    DbArtists(DatabaseClient client, JsonMapper json) {
        this.client = client;
        this.json = json;
    }

    /** The Artist columns to select from a table or alias. */
    private static String columns(String table) {
        return Stream.of("id", "name", "kind", "kind_source", "origin", "active_since", "bio", "bio_url", "website")
                .map(column -> table + "." + column).collect(Collectors.joining(", "))
                + ", " + table + ".detail_sources::text AS detail_sources";
    }

    /**
     * Insert-then-select, so that two uploads naming a new artist at once end up on the same row: the unique index
     * on lower(name) makes the loser's insert do nothing.
     */
    @Override
    public Mono<Artist> findOrCreate(String name) {
        return findOrCreateReported(name).map(Created::artist);
    }

    @Override
    public Mono<Created> findOrCreateReported(String name) {
        if (name == null || name.isBlank()) {
            return Mono.empty();
        }
        var trimmed = name.trim();
        return client.sql("INSERT INTO track_artists (id, name) VALUES (:id, :name) ON CONFLICT (lower(name)) DO NOTHING")
                .bind("id", UUID.randomUUID().toString())
                .bind("name", trimmed)
                .fetch().rowsUpdated()
                .flatMap(inserted -> client.sql("SELECT " + COLUMNS + " FROM track_artists WHERE lower(name) = lower(:name)")
                        .bind("name", trimmed)
                        .map(this::toArtist)
                        .one()
                        .map(artist -> new Created(artist, inserted > 0)));
    }

    @Override
    public Flux<Artist> findAllById(Collection<String> ids) {
        if (ids.isEmpty()) {
            return Flux.empty();
        }
        return client.sql("SELECT " + COLUMNS + " FROM track_artists WHERE id IN (:ids)")
                .bind("ids", ids)
                .map(this::toArtist)
                .all();
    }

    private Artist toArtist(Readable row) {
        return new Artist(row.get("id", String.class), row.get("name", String.class),
                ArtistKind.fromColumn(row.get("kind", String.class)), row.get("kind_source", String.class),
                row.get("origin", String.class), row.get("active_since", Integer.class), row.get("bio", String.class),
                row.get("bio_url", String.class), row.get("website", String.class), sources(row.get("detail_sources", String.class)));
    }

    private Map<String, String> sources(String text) {
        var sources = new HashMap<String, String>();
        if (text != null) {
            json.readTree(text).properties().forEach(entry -> sources.put(entry.getKey(), entry.getValue().asString()));
        }
        return sources;
    }

    @Override
    public Mono<Artist> findByName(String name) {
        if (name == null || name.isBlank()) {
            return Mono.empty();
        }
        return client.sql("SELECT " + COLUMNS + " FROM track_artists WHERE lower(name) = lower(:name)")
                .bind("name", name.trim())
                .map(this::toArtist)
                .one();
    }

    /**
     * The one place a name is normalised, applied in SQL to the column and to the parameter alike: lower case, no
     * punctuation, single spaces, no leading "the".
     */
    private static String normalised(String expression) {
        return "regexp_replace(trim(regexp_replace(regexp_replace(lower(" + expression
                + "), '[^[:alnum:][:space:]]', '', 'g'), '[[:space:]]+', ' ', 'g')), '^the ', '')";
    }

    @Override
    public Flux<Artist> findDeclaredBands(String name) {
        if (name == null || name.isBlank()) {
            return Flux.empty();
        }
        return client.sql("SELECT " + COLUMNS + " FROM track_artists WHERE kind = 'band' AND kind_source IS NULL AND "
                        + normalised("name") + " = " + normalised("CAST(:name AS TEXT)") + " AND " + normalised("name") + " <> ''"
                        + " ORDER BY lower(name), id")
                .bind("name", name)
                .map(this::toArtist)
                .all();
    }

    @Override
    public Mono<Artist> find(String id) {
        return client.sql("SELECT " + COLUMNS + " FROM track_artists WHERE id = :id")
                .bind("id", id)
                .map(this::toArtist)
                .one();
    }

    @Override
    public Mono<Void> rename(String id, String name) {
        return client.sql("UPDATE track_artists SET name = :name WHERE id = :id").bind("name", name).bind("id", id).then();
    }

    @Override
    public Mono<Void> setKind(String id, ArtistKind kind) {
        var spec = client.sql("UPDATE track_artists SET kind = :kind, kind_source = NULL WHERE id = :id").bind("id", id);
        return (kind == null ? spec.bindNull("kind", String.class) : spec.bind("kind", kind.column())).then();
    }

    @Override
    public Flux<Artist> members(String bandId) {
        return memberships(bandId).map(Membership::artist);
    }

    @Override
    public Flux<Artist> bands(String musicianId) {
        return bandMemberships(musicianId).map(Membership::artist);
    }

    @Override
    public Flux<Membership> memberships(String bandId) {
        return client.sql("SELECT " + columns("a") + ", m.member_from, m.member_until FROM track_band_members m"
                        + " JOIN track_artists a ON a.id = m.musician_id WHERE m.band_id = :id ORDER BY lower(a.name), a.id")
                .bind("id", bandId)
                .map(this::toMembership)
                .all();
    }

    @Override
    public Flux<Membership> bandMemberships(String musicianId) {
        return client.sql("SELECT " + columns("a") + ", m.member_from, m.member_until FROM track_band_members m"
                        + " JOIN track_artists a ON a.id = m.band_id WHERE m.musician_id = :id ORDER BY lower(a.name), a.id")
                .bind("id", musicianId)
                .map(this::toMembership)
                .all();
    }

    private Membership toMembership(Readable row) {
        return new Membership(toArtist(row), row.get("member_from", Integer.class), row.get("member_until", Integer.class));
    }

    @Override
    public Mono<Void> replaceMembers(String bandId, List<Member> members) {
        var delete = client.sql("DELETE FROM track_band_members WHERE band_id = :id").bind("id", bandId).then();
        if (members.isEmpty()) {
            return delete;
        }
        var insert = Flux.fromIterable(members)
                .concatMap(member -> {
                    var spec = client.sql("INSERT INTO track_band_members (band_id, musician_id, member_from, member_until) VALUES (:band, :member, :from, :until)")
                            .bind("band", bandId).bind("member", member.id());
                    spec = member.from() == null ? spec.bindNull("from", Integer.class) : spec.bind("from", member.from());
                    spec = member.until() == null ? spec.bindNull("until", Integer.class) : spec.bind("until", member.until());
                    return spec.then();
                })
                .then();
        // A member an Account names is a Musician it declared, unless it was classified already
        var classify = client.sql("UPDATE track_artists SET kind = 'musician', kind_source = CASE WHEN kind IS NULL THEN NULL ELSE kind_source END WHERE id IN (:ids)")
                .bind("ids", members.stream().map(Member::id).toList()).then();
        return delete.then(insert).then(classify);
    }

    @Override
    public Mono<Void> replaceBands(String musicianId, List<Member> bands) {
        var delete = client.sql("DELETE FROM track_band_members WHERE musician_id = :id").bind("id", musicianId).then();
        if (bands.isEmpty()) {
            return delete;
        }
        // A NULL source: the membership is declared, so a Source's members do not replace the Band's any more
        var insert = Flux.fromIterable(bands)
                .concatMap(band -> {
                    var spec = client.sql("INSERT INTO track_band_members (band_id, musician_id, member_from, member_until) VALUES (:band, :member, :from, :until)")
                            .bind("band", band.id()).bind("member", musicianId);
                    spec = band.from() == null ? spec.bindNull("from", Integer.class) : spec.bind("from", band.from());
                    spec = band.until() == null ? spec.bindNull("until", Integer.class) : spec.bind("until", band.until());
                    return spec.then();
                })
                .then();
        // Each Band named becomes one and the Artist a Musician, declared unless already classified (as replaceMembers does)
        var classifyBands = client.sql("UPDATE track_artists SET kind = 'band', kind_source = CASE WHEN kind IS NULL THEN NULL ELSE kind_source END WHERE id IN (:ids)")
                .bind("ids", bands.stream().map(Member::id).toList()).then();
        var classifyMusician = client.sql("UPDATE track_artists SET kind = 'musician', kind_source = CASE WHEN kind IS NULL THEN NULL ELSE kind_source END WHERE id = :id")
                .bind("id", musicianId).then();
        return delete.then(insert).then(classifyBands).then(classifyMusician);
    }

    @Override
    public Mono<Boolean> fillKind(String id, ArtistKind kind, String source, Collection<String> outranks) {
        var replaceable = outranks.isEmpty() ? "" : " OR kind_source IN (:outranks)";
        var spec = client.sql("UPDATE track_artists SET kind = :kind, kind_source = :source WHERE id = :id AND (kind IS NULL" + replaceable + ")")
                .bind("kind", kind.column()).bind("source", source).bind("id", id);
        if (!outranks.isEmpty()) {
            spec = spec.bind("outranks", outranks);
        }
        return spec.fetch().rowsUpdated().map(rows -> rows > 0);
    }

    @Override
    public Mono<Boolean> membersReplaceable(String bandId, Collection<String> outranks) {
        var kept = outranks.isEmpty() ? "TRUE" : "source IS NULL OR source NOT IN (:outranks)";
        var spec = client.sql("SELECT count(*) AS n FROM track_band_members WHERE band_id = :id AND (" + kept + ")")
                .bind("id", bandId);
        if (!outranks.isEmpty()) {
            spec = spec.bind("outranks", outranks);
        }
        return spec.map(row -> row.get("n", Long.class)).one().map(n -> n == 0);
    }

    @Override
    public Mono<Void> fillMembers(String bandId, List<Member> members, String source) {
        var delete = client.sql("DELETE FROM track_band_members WHERE band_id = :id").bind("id", bandId).then();
        if (members.isEmpty()) {
            return delete;
        }
        var memberIds = members.stream().map(Member::id).toList();
        var insert = Flux.fromIterable(members)
                .concatMap(member -> {
                    var spec = client.sql("INSERT INTO track_band_members (band_id, musician_id, member_from, member_until, source) VALUES (:band, :member, :from, :until, :source)")
                            .bind("band", bandId).bind("member", member.id()).bind("source", source);
                    spec = member.from() == null ? spec.bindNull("from", Integer.class) : spec.bind("from", member.from());
                    spec = member.until() == null ? spec.bindNull("until", Integer.class) : spec.bind("until", member.until());
                    return spec.then();
                })
                .then();
        // Only an unclassified member becomes a Musician, found by the same source; a declared kind stays
        var classify = client.sql("UPDATE track_artists SET kind = 'musician', kind_source = :source WHERE id IN (:ids) AND kind IS NULL")
                .bind("source", source).bind("ids", memberIds).then();
        return delete.then(insert).then(classify);
    }

    @Override
    public Mono<Void> setDetails(String id, ArtistDetails details) {
        var declared = new LinkedHashMap<String, String>();
        if (details.origin() != null) declared.put("origin", "declared");
        if (details.activeSince() != null) declared.put("activeSince", "declared");
        if (!details.instruments().isEmpty()) declared.put("instruments", "declared");
        if (details.bio() != null) declared.put("bio", "declared");
        if (details.website() != null) declared.put("website", "declared");
        var cleared = "detail_sources - 'origin' - 'activeSince' - 'instruments' - 'bio' - 'website'";
        var spec = client.sql("UPDATE track_artists SET origin = :origin, active_since = :since, bio = :bio, bio_url = NULL, website = :website, "
                        + "detail_sources = (" + cleared + ") || CAST(:sources AS jsonb) WHERE id = :id")
                .bind("id", id).bind("sources", json.writeValueAsString(declared));
        spec = details.origin() == null ? spec.bindNull("origin", String.class) : spec.bind("origin", details.origin());
        spec = details.activeSince() == null ? spec.bindNull("since", Integer.class) : spec.bind("since", details.activeSince());
        spec = details.bio() == null ? spec.bindNull("bio", String.class) : spec.bind("bio", details.bio());
        spec = details.website() == null ? spec.bindNull("website", String.class) : spec.bind("website", details.website());
        return spec.then().then(replaceInstruments(id, details.instruments()));
    }

    private Mono<Void> replaceInstruments(String id, List<String> names) {
        return client.sql("DELETE FROM track_artist_instruments WHERE artist_id = :id").bind("id", id).then()
                .then(Flux.fromIterable(names)
                        .concatMap(name -> client.sql("INSERT INTO track_artist_instruments (artist_id, name) VALUES (:id, :name) ON CONFLICT DO NOTHING")
                                .bind("id", id).bind("name", name).then())
                        .then());
    }

    @Override
    public Mono<Boolean> fillDetail(String id, String detail, Object value, String source, Collection<String> outranks) {
        var column = DETAIL_COLUMNS.get(detail);
        if (column == null) {
            return Mono.error(new IllegalArgumentException("Unknown artist detail: " + detail));
        }
        var replaceable = outranks.isEmpty() ? "" : " OR detail_sources ->> CAST(:detail AS TEXT) IN (:outranks)";
        var spec = client.sql("UPDATE track_artists SET " + column + " = :value, "
                        + "detail_sources = detail_sources || jsonb_build_object(CAST(:detail AS TEXT), CAST(:source AS TEXT)) "
                        + "WHERE id = :id AND (" + column + " IS NULL" + replaceable + ")")
                .bind("value", value).bind("detail", detail).bind("source", source).bind("id", id);
        if (!outranks.isEmpty()) {
            spec = spec.bind("outranks", outranks);
        }
        return spec.fetch().rowsUpdated().map(rows -> rows > 0);
    }

    @Override
    public Mono<Boolean> fillBio(String id, String bio, String bioUrl, String source, Collection<String> outranks) {
        var replaceable = outranks.isEmpty() ? "" : " OR detail_sources ->> 'bio' IN (:outranks)";
        var spec = client.sql("UPDATE track_artists SET bio = :bio, bio_url = :url, "
                        + "detail_sources = detail_sources || jsonb_build_object('bio', CAST(:source AS TEXT)) "
                        + "WHERE id = :id AND (bio IS NULL OR btrim(bio) = ''" + replaceable + ")")
                .bind("bio", bio).bind("source", source).bind("id", id);
        spec = bioUrl == null ? spec.bindNull("url", String.class) : spec.bind("url", bioUrl);
        if (!outranks.isEmpty()) {
            spec = spec.bind("outranks", outranks);
        }
        return spec.fetch().rowsUpdated().map(rows -> rows > 0);
    }

    @Override
    public Mono<Boolean> photoReplaceable(String id, Collection<String> outranks) {
        var replaceable = outranks.isEmpty() ? "" : " OR detail_sources ->> 'photo' IN (:outranks)";
        var spec = client.sql("SELECT count(*) AS n FROM track_artists WHERE id = :id AND (NOT (detail_sources ? 'photo')" + replaceable + ")")
                .bind("id", id);
        if (!outranks.isEmpty()) {
            spec = spec.bind("outranks", outranks);
        }
        return spec.map(row -> row.get("n", Long.class)).one().map(n -> n > 0);
    }

    @Override
    public Mono<Boolean> fillInstruments(String id, List<String> names, String source, Collection<String> outranks) {
        var replaceable = outranks.isEmpty() ? "" : " OR detail_sources ->> 'instruments' IN (:outranks)";
        var claim = client.sql("UPDATE track_artists SET detail_sources = detail_sources || jsonb_build_object('instruments', CAST(:source AS TEXT)) "
                        + "WHERE id = :id AND (NOT EXISTS (SELECT 1 FROM track_artist_instruments WHERE artist_id = :id)" + replaceable + ")")
                .bind("source", source).bind("id", id);
        if (!outranks.isEmpty()) {
            claim = claim.bind("outranks", outranks);
        }
        return claim.fetch().rowsUpdated().flatMap(rows -> rows == 0 ? Mono.just(false)
                : replaceInstruments(id, names).thenReturn(true));
    }

    @Override
    public Flux<String> instruments(String id) {
        return client.sql("SELECT name FROM track_artist_instruments WHERE artist_id = :id ORDER BY lower(name), name")
                .bind("id", id).map(row -> row.get("name", String.class)).all();
    }

    @Override
    public Mono<ArtistCounts> counts(String id) {
        return client.sql("""
                        SELECT (SELECT count(*) FROM track_tracks WHERE artist_id = :id) AS tracks,
                               (SELECT count(*) FROM track_albums WHERE artist_id = :id) AS albums,
                               (SELECT count(DISTINCT p.tune_id) FROM track_performances p
                                        JOIN track_tracks t ON t.id = p.track_id WHERE t.artist_id = :id) AS tunes""")
                .bind("id", id)
                .map(row -> new ArtistCounts(row.get("tracks", Long.class), row.get("albums", Long.class), row.get("tunes", Long.class)))
                .one();
    }

    @Override
    public Mono<Void> markPhoto(String id, String source) {
        return client.sql("UPDATE track_artists SET detail_sources = detail_sources || jsonb_build_object('photo', CAST(:source AS TEXT)) WHERE id = :id")
                .bind("source", source == null ? "declared" : source).bind("id", id).then();
    }

    @Override
    public Mono<Void> clearPhoto(String id) {
        return client.sql("UPDATE track_artists SET detail_sources = detail_sources - 'photo' WHERE id = :id").bind("id", id).then();
    }

    /** The share, from 0 to 1, of kind, instruments, origin, active since and bio that an Artist `a` has set. */
    private static final String COMPLETENESS = """
            ((CASE WHEN a.kind IS NOT NULL THEN 1 ELSE 0 END)
            + (CASE WHEN EXISTS (SELECT 1 FROM track_artist_instruments i WHERE i.artist_id = a.id) THEN 1 ELSE 0 END)
            + (CASE WHEN btrim(coalesce(a.origin, '')) <> '' THEN 1 ELSE 0 END)
            + (CASE WHEN a.active_since IS NOT NULL THEN 1 ELSE 0 END)
            + (CASE WHEN btrim(coalesce(a.bio, '')) <> '' THEN 1 ELSE 0 END)) / 5.0""";

    @Override
    public Flux<ArtistRow> findPage(ArtistQuery query, long afterCount, String afterNameKey, String afterId, int limit) {
        var inner = new java.util.ArrayList<String>();
        if (query.name() != null) {
            inner.add("position(lower(:name) IN lower(a.name)) > 0");
        }
        if (query.unclassified()) {
            inner.add("a.kind IS NULL");
        } else if (query.kind() != null) {
            inner.add("a.kind = :kind");
        }
        if (query.instrument() != null) {
            inner.add("EXISTS (SELECT 1 FROM track_artist_instruments i WHERE i.artist_id = a.id AND lower(i.name) = lower(:instrument))");
        }
        var outer = new java.util.ArrayList<String>();
        if (query.needsInfo()) {
            outer.add("completeness < 0.5");
        }
        var sort = query.sort();
        if (afterId != null) {
            outer.add(sort.byCount()
                    ? "(" + sort.column() + " < :afterCount OR (" + sort.column() + " = :afterCount AND (name_key, id) > (:afterNameKey, :afterId)))"
                    : "(name_key, id) > (:afterNameKey, :afterId)");
        }
        var sql = "SELECT * FROM (SELECT " + COLUMNS.replace("track_artists.", "a.") + ", lower(a.name) AS name_key, "
                + "(SELECT count(*) FROM track_tracks WHERE artist_id = a.id) AS tracks, "
                + "(SELECT count(*) FROM track_albums WHERE artist_id = a.id) AS albums, "
                + "(SELECT count(DISTINCT p.tune_id) FROM track_performances p JOIN track_tracks t ON t.id = p.track_id WHERE t.artist_id = a.id) AS tunes, "
                + "CAST(" + COMPLETENESS + " AS float8) AS completeness "
                + "FROM track_artists a" + (inner.isEmpty() ? "" : " WHERE " + String.join(" AND ", inner)) + ") listed"
                + (outer.isEmpty() ? "" : " WHERE " + String.join(" AND ", outer))
                + " ORDER BY " + (sort.byCount() ? sort.column() + " DESC, " : "") + "name_key, id LIMIT :limit";
        var spec = client.sql(sql).bind("limit", limit);
        if (query.name() != null) {
            spec = spec.bind("name", query.name());
        }
        if (!query.unclassified() && query.kind() != null) {
            spec = spec.bind("kind", query.kind().column());
        }
        if (query.instrument() != null) {
            spec = spec.bind("instrument", query.instrument());
        }
        if (afterId != null) {
            spec = spec.bind("afterNameKey", afterNameKey).bind("afterId", afterId);
            if (sort.byCount()) {
                spec = spec.bind("afterCount", afterCount);
            }
        }
        return spec.map(row -> new ArtistRow(toArtist(row), List.of(),
                        new ArtistCounts(row.get("tracks", Long.class), row.get("albums", Long.class), row.get("tunes", Long.class)),
                        row.get("completeness", Double.class)))
                .all().collectList()
                .flatMapMany(rows -> instrumentsOf(rows.stream().map(row -> row.artist().id()).toList())
                        .flatMapMany(byArtist -> Flux.fromIterable(rows).map(row -> new ArtistRow(row.artist(),
                                byArtist.getOrDefault(row.artist().id(), List.of()), row.counts(), row.completeness()))));
    }

    private Mono<Map<String, List<String>>> instrumentsOf(List<String> ids) {
        if (ids.isEmpty()) {
            return Mono.just(Map.of());
        }
        return client.sql("SELECT artist_id, name FROM track_artist_instruments WHERE artist_id IN (:ids) ORDER BY lower(name), name")
                .bind("ids", ids)
                .map(row -> Map.entry(row.get("artist_id", String.class), row.get("name", String.class)))
                .all()
                .collect(Collectors.groupingBy(Map.Entry::getKey, Collectors.mapping(Map.Entry::getValue, Collectors.toList())));
    }

    @Override
    public Flux<TuneCount> topTunes(String artistId, int limit) {
        return client.sql("""
                        SELECT p.tune_id, count(DISTINCT t.id) AS tracks
                        FROM track_performances p JOIN track_tracks t ON t.id = p.track_id
                        WHERE t.artist_id = :id AND p.tune_id IS NOT NULL
                        GROUP BY p.tune_id ORDER BY tracks DESC, p.tune_id LIMIT :limit""")
                .bind("id", artistId).bind("limit", limit)
                .map(row -> new TuneCount(row.get("tune_id", String.class), row.get("tracks", Long.class)))
                .all();
    }
}
