package org.tunelad.track.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
import io.swagger.v3.oas.annotations.headers.Header;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.multipart.FilePart;
import org.springframework.web.bind.annotation.*;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import jakarta.validation.Valid;
import org.tunelad.account.AccountRef;
import org.tunelad.account.CurrentAccount;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.track.TrackDTO;
import org.tunelad.track.TrackFormat;
import org.tunelad.track.TrackOwner;
import org.tunelad.track.TrackPage;
import org.tunelad.track.TrackService;
import org.tunelad.track.command.AddTrackCommand;
import org.tunelad.track.command.AttachAudio;
import org.tunelad.track.command.DeleteTrackCommand;
import org.tunelad.track.command.PerformanceInput;
import org.tunelad.track.command.UpdateTrackCommand;
import org.tunelad.track.internal.TrackBatchService;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.util.List;


@RequiredArgsConstructor
@RestController
@Tag(name = "Tracks", description = "Tracks API")
@RequestMapping(value = "api/tracks", produces = {MediaType.APPLICATION_JSON_VALUE, "application/vnd.api+json"})
public class TrackController {

    private static final int MAX_LIMIT = 100;

    private final TrackService service;

    private final TrackBatchService batch;

    private final CurrentAccount currentAccount;

    private final JsonMapper objectMapper;

    @GetMapping
    @Operation(summary = "Find tracks",
            description = "Returns a page of tracks, newest first (by creation time, then id). BREAKING: the answer is a page "
                    + "`{items, nextCursor}`, no longer an array. Pass the nextCursor of a page as `after` to get the following one; "
                    + "nextCursor is null on the last page.")
    @ApiResponse(responseCode = "200", description = "The page of tracks")
    @ApiResponse(responseCode = "400", description = "A limit outside 1 to 100, or an after that is not a cursor", content = @Content)
    public Mono<TrackPage> list(
            @Parameter(description = "Page size, 1 to 100") @RequestParam(defaultValue = "50") int limit,
            @Parameter(description = "The nextCursor of the previous page; omit for the first page") @RequestParam(required = false) String after,
            @Parameter(description = "When true, only the tracks to review: not a session recording, not a catalogue track, "
                    + "and with no album or no set. Same order and paging; defaults to false") @RequestParam(defaultValue = "false") boolean review) {
        if (limit < 1 || limit > MAX_LIMIT) {
            return Mono.error(new BadRequestException("limit must be between 1 and " + MAX_LIMIT));
        }
        return service.findPage(after, limit, review);
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Upload a track",
            description = "Stores a track with its audio, owned by the authenticated user, and returns it. Only `file` "
                    + "is required. The audio format is told by the file name's extension: mp3, m4a, ogg, flac, wav or wma. "
                    + "Files over 100 MB are refused. A track given no `title` is titled with its file name without the extension; "
                    + "shortly after the upload, the file's tags fill the title, description, artist and album that were left "
                    + "blank, announced by the `track.indexed` live event. A blank text part counts as omitted. BREAKING: a track's "
                    + "`description` may now be absent. The optional `setId` makes the track record an existing set, with one "
                    + "performance per tune of that set; without it the track has no set and no performances. The optional `performances` part is a JSON array with one object per tune, in "
                    + "the set's order, each with optional `startOffsetSeconds` (0 to 86400, default 0), `key` (at most 30 "
                    + "characters) and `notes` (at most 2000), e.g. `[{\"startOffsetSeconds\":0,\"key\":\"Em\"},{\"startOffsetSeconds\":95.5,\"key\":\"G\"}]`. "
                    + "The optional `catalogueTrackId` attaches the file to that catalogue track instead of creating a track, exactly like "
                    + "`POST /api/tracks/{id}/audio` (the catalogue track keeps its title, album, performances and set, so the other text parts, "
                    + "`setId` and `performances` are ignored) and answers 201 with that track. The server computes the SHA-256 of the audio: audio "
                    + "identical to that of a track already stored is refused with 409, naming the existing track's id, and nothing is stored, "
                    + "unless the optional part `allowDuplicate` is `true`. The optional part `sessionRecording` (`true` or `false`, default `false`) declares "
                    + "the track a Session recording, shown as `sessionRecording` in the track; it is never inferred, and such a track gets no album from "
                    + "`albumHint`. The optional part `albumHint` is the title of the folder the file came from: when the file's tags have been read "
                    + "and neither `album` nor the tags give an album, the track takes an album of that title by its artist (shared by the tracks "
                    + "of that artist with the same hint, ignoring case and surrounding whitespace), or an album with no artist when it has none. "
                    + "The track's `artist` and `album` (declared, read from the tags or hinted) are stored as best effort: unless the track is a Session recording, "
                    + "an album with that title (and that artist, or no artist) is found, ignoring case and surrounding whitespace, or created, and the track is on it (`albumId`); "
                    + "a failure to store the album never fails the upload. Both parts "
                    + "are ignored with `catalogueTrackId`. The optional part `matchCatalogue` (`true` or `false`, default `false`) lets the file take the place of a "
                    + "catalogue track: when `artist` and `album` name an album of the system and exactly one of its catalogue tracks without audio has the upload's title "
                    + "(its `title`, else its file name without the extension) ignoring case, punctuation, surrounding whitespace and a leading track number "
                    + "(\"01 Five and Drive\" matches \"Five and Drive\"), the audio is attached to that catalogue track exactly like `catalogueTrackId` does, in the upload's "
                    + "own transaction, and the answer is 201 with that track; the other text parts, `setId` and `performances` are then ignored. With no match, "
                    + "several matches, no artist or album, or a Session recording, the file becomes a track of its own as usual.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Track stored",
                    headers = @Header(name = HttpHeaders.LOCATION, description = "The track's URL, `/api/tracks/{id}`"),
                    content = @Content(schema = @Schema(implementation = TrackDTO.class))),
            @ApiResponse(responseCode = "400", description = "The file part is missing, the set does not exist, or the performances are given without a set or are not one valid entry per tune of the set", content = @Content),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Browser session request without a valid CSRF token", content = @Content),
            @ApiResponse(responseCode = "404", description = "`catalogueTrackId` names no track", content = @Content),
            @ApiResponse(responseCode = "409", description = "`catalogueTrackId` names a track that has audio already, or the audio is the audio of a track already stored (the message names that track's id) and `allowDuplicate` is not `true`", content = @Content),
            @ApiResponse(responseCode = "413", description = "The audio file is larger than 100 MB", content = @Content),
            @ApiResponse(responseCode = "415", description = "The file is not an mp3, m4a, ogg, flac, wav or wma file", content = @Content)
    })
    public Mono<ResponseEntity<TrackDTO>> create(
            @Parameter(description = "A catalogue track to attach the file to instead of creating a track")
            @RequestPart(name = "catalogueTrackId", required = false) String catalogueTrackId,
            @RequestPart(name = "title", required = false) String title,
            @RequestPart(name = "description", required = false) String description,
            @RequestPart(name = "setId", required = false) String setId,
            @RequestPart(name = "performances", required = false) String performances,
            @RequestPart(name = "artist", required = false) String artist,
            @RequestPart(name = "album", required = false) String album,
            @Parameter(description = "`true` to store the track although its audio is that of a track already stored; any other value, or none, refuses it with 409")
            @RequestPart(name = "allowDuplicate", required = false) String allowDuplicate,
            @Parameter(description = "`true` to declare the track a Session recording (recorded at a session): it gets no album from `albumHint`. Declared, never inferred; default `false`")
            @RequestPart(name = "sessionRecording", required = false) String sessionRecording,
            @Parameter(description = "The title suggested by the folder the file came from. Kept with the track, and used as its album only if no `album` is given, the file's tags give none and the track is not a Session recording; tracks of one artist (or of none) with the same hint (ignoring case and surrounding whitespace) share one album")
            @RequestPart(name = "albumHint", required = false) String albumHint,
            @Parameter(description = "`true` to let the file take the place of the one catalogue track of the album `artist` and `album` name whose title is the upload's (ignoring case, punctuation, whitespace and a leading track number); with no single match the file is a track of its own. Default `false`")
            @RequestPart(name = "matchCatalogue", required = false) String matchCatalogue,
            @RequestPart("file") FilePart filePart) {
        List<PerformanceInput> inputs;
        try {
            inputs = StringUtils.hasText(performances)
                    ? objectMapper.readValue(performances, new TypeReference<List<PerformanceInput>>() {})
                    : null;
        } catch (JacksonException e) {
            return Mono.error(new BadRequestException("The performances are not a JSON array of objects."));
        }
        var format = TrackFormat.forFile(filePart.filename());
        if (format.isEmpty()) {
            return Mono.error(new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "Supported audio formats are mp3, m4a, ogg, flac, wav and wma."));
        }
        if (StringUtils.hasText(catalogueTrackId)) {
            return authenticatedAccount()
                    .map(account -> new AttachAudio(catalogueTrackId.trim(), filePart.content(), format.get(),
                            new TrackOwner(account.id(), account.displayName()), isTrue(allowDuplicate)))
                    .flatMap(service::execute)
                    .map(track -> ResponseEntity.created(URI.create("/api/tracks/" + track.id())).body(track));
        }
        return authenticatedAccount()
                .map(account -> new AddTrackCommand(title, filePart.filename(), artist, album, description,
                        StringUtils.hasText(setId) ? setId.trim() : null, inputs, filePart.content(),
                        format.get(), new TrackOwner(account.id(), account.displayName()), isTrue(allowDuplicate),
                        isTrue(sessionRecording), albumHint, isTrue(matchCatalogue)))
                .flatMap(service::execute)
                .map(track -> ResponseEntity.created(URI.create("/api/tracks/" + track.id())).body(track));
    }

    @PostMapping(value = "{id}/audio", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Attach audio to a catalogue track",
            description = "Stores the `file` as the audio of a catalogue track (a track on an album that has no audio yet), under the same "
                    + "formats (mp3, m4a, ogg, flac, wav or wma) and 100 MB limit as an upload. The authenticated user becomes its owner and "
                    + "the track becomes an ordinary track that keeps its album, album position, title, performances and set. Its tags are "
                    + "read like an upload's, without replacing its title or artist. Audio identical to that of another track is refused with 409, "
                    + "naming it, unless the optional part `allowDuplicate` is `true`.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Audio attached", content = @Content(schema = @Schema(implementation = TrackDTO.class))),
            @ApiResponse(responseCode = "400", description = "The file part is missing", content = @Content),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Browser session request without a valid CSRF token", content = @Content),
            @ApiResponse(responseCode = "404", description = "Track not found", content = @Content),
            @ApiResponse(responseCode = "409", description = "The track has audio already (it is not a catalogue track), or the audio is the audio of another track (the message names that track's id) and `allowDuplicate` is not `true`", content = @Content),
            @ApiResponse(responseCode = "413", description = "The audio file is larger than 100 MB", content = @Content),
            @ApiResponse(responseCode = "415", description = "The file is not an mp3, m4a, ogg, flac, wav or wma file", content = @Content)
    })
    public Mono<TrackDTO> attachAudio(@Parameter(description = "Catalogue track ID", required = true) @PathVariable String id,
                                      @Parameter(description = "`true` to attach the file although its audio is that of a track already stored; any other value, or none, refuses it with 409")
                                      @RequestPart(name = "allowDuplicate", required = false) String allowDuplicate,
                                      @RequestPart("file") FilePart filePart) {
        var format = TrackFormat.forFile(filePart.filename());
        if (format.isEmpty()) {
            return Mono.error(new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "Supported audio formats are mp3, m4a, ogg, flac, wav and wma."));
        }
        return authenticatedAccount()
                .map(account -> new AttachAudio(id, filePart.content(), format.get(),
                        new TrackOwner(account.id(), account.displayName()), isTrue(allowDuplicate)))
                .flatMap(service::execute);
    }

    @GetMapping("{id}/catalogue-suggestions")
    @Operation(summary = "Suggest catalogue tracks for a track",
            description = "Lists the catalogue tracks of the track's artist whose title matches its own ignoring case, punctuation and "
                    + "surrounding whitespace (for an imported catalogue track the listed tune names, joined, count as its title). "
                    + "Empty when the track has no artist or is a catalogue track itself. Needs no authentication.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "The matching catalogue tracks, possibly none",
                    content = @Content(array = @io.swagger.v3.oas.annotations.media.ArraySchema(schema = @Schema(implementation = TrackDTO.class)))),
            @ApiResponse(responseCode = "404", description = "Track not found", content = @Content)
    })
    public Flux<TrackDTO> catalogueSuggestions(@Parameter(description = "Track ID", required = true) @PathVariable String id) {
        return service.catalogueSuggestions(id);
    }

    @PutMapping(value = "{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Edit a track",
            description = "Replaces the track's title, description, artist and album; only the title is required, and an omitted description, "
                    + "artist or album is cleared; the track is put on the album of its new title and artist (created when absent; an album with no artist when the track has none), "
                    + "or on none when the title is cleared, and a Session recording is on none. BREAKING: the description is no longer required. An omitted `performances` leaves the performances unchanged; given, it replaces their start offset, key and "
                    + "notes, one entry per performance in order. The set, audio, format and owner stay unchanged. Only the track's owner or an administrator "
                    + "may edit it.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Track updated", content = @Content(schema = @Schema(implementation = TrackDTO.class))),
            @ApiResponse(responseCode = "400", description = "Title missing or blank, or performances that are not one valid entry per performance of the track", content = @Content),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Not the track's owner or an administrator, or a browser session request without a valid CSRF token", content = @Content),
            @ApiResponse(responseCode = "404", description = "Track not found", content = @Content)
    })
    public Mono<TrackDTO> edit(@Parameter(description = "Track ID", required = true) @PathVariable String id,
                               @Valid @RequestBody TrackEdit edit) {
        return authenticatedAccount()
                .map(account -> new UpdateTrackCommand(id, edit.title(), edit.artist(), edit.album(),
                        edit.description(), edit.performances(), account))
                .flatMap(service::execute);
    }

    @PatchMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Set the artist of several tracks",
            description = "Gives each of the tracks the artist of this name, found ignoring case and surrounding whitespace or created on first use, "
                    + "in one transaction. Each track must be one the account may change (its owner, or an administrator; a catalogue track is "
                    + "open to any account), otherwise the whole request is refused and no track changes. An id named twice counts once.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Artist set", content = @Content),
            @ApiResponse(responseCode = "400", description = "The artist is blank, or a track id is", content = @Content),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "A track is not the account's to change, or a browser session request without a valid CSRF token", content = @Content),
            @ApiResponse(responseCode = "404", description = "A track was not found", content = @Content)
    })
    public Mono<Void> setArtist(@RequestBody TracksArtistEdit edit) {
        return authenticatedAccount().flatMap(account -> batch.setArtist(edit.trackIds(), edit.artist(), account));
    }

    @DeleteMapping(value = "{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a track",
            description = "Deletes the track and its audio. Only the track's owner or an administrator may delete it.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Track deleted", content = @Content),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Not the track's owner or an administrator, or a browser session request without a valid CSRF token", content = @Content),
            @ApiResponse(responseCode = "404", description = "Track not found", content = @Content)
    })
    public Mono<Void> delete(@Parameter(description = "Track ID", required = true) @PathVariable String id) {
        return authenticatedAccount()
                .map(account -> new DeleteTrackCommand(id, account))
                .flatMap(service::execute);
    }

    private static boolean isTrue(String part) {
        return part != null && part.strip().equalsIgnoreCase("true");
    }

    /** Security only lets authenticated requests through: the error guards against a misconfiguration. */
    private Mono<AccountRef> authenticatedAccount() {
        return currentAccount.get()
                .switchIfEmpty(Mono.error(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED)));
    }

    @GetMapping(value = "{id}")
    @Operation(summary = "Find a track by ID", description = "Returns a single track")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "track found", content = @Content(schema = @Schema(implementation = TrackDTO.class))),
            @ApiResponse(responseCode = "400", description = "Invalid ID supplied", content = @Content),
            @ApiResponse(responseCode = "404", description = "Track not found", content = @Content)
    })
    public Mono<ResponseEntity<TrackDTO>> get(@Parameter(description = "Track ID", required = true) @PathVariable String id) {
        return service.findById(id)
                .map(ResponseEntity::ok)
                .defaultIfEmpty(ResponseEntity.notFound().build());
    }

}
