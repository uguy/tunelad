# track Specification

## Purpose
Manage the track library through the REST API and the UI: upload a track with its audio file and metadata, browse and fetch tracks, and let a track's owner or an administrator edit its metadata or delete it. Playing the stored audio is covered by the `media` capability.

## Requirements

### Requirement: Upload a track
The system SHALL accept a multipart upload on `POST /api/tracks` from an authenticated user whose only required part is `file` (the audio file), with the optional parts `title`, `description`, `artist`, `album`, `setId` (the id of an existing Set) and `performances`. It SHALL store the track with its audio and the uploader as its owner, and respond 201 Created with the stored track as a JSON object and a `Location` header giving the track's URL `/api/tracks/{id}`. A blank text part SHALL count as omitted. A track uploaded without a `title` SHALL be titled with its file name without the extension, cut to 80 characters (`Untitled` when nothing is left). A track with a Set SHALL have one Performance per Tune of its Set, in the Set's order; a track without a Set has none. `performances` is a JSON array with one object per Tune, in Set order, each with optional `startOffsetSeconds` (a number of at least 0, default 0), `key` (text of at most 30 characters) and `notes` (text of at most 2000 characters); it needs a `setId`, and when it is omitted every Performance takes the defaults.

#### Scenario: Upload with all metadata
- **GIVEN** a Set of the Tunes "Cooley's" then "The Kesh" exists
- **WHEN** an authenticated client uploads an mp3 file with a title, description, artist, album and that `setId`
- **THEN** the response status is 201 Created
- **AND** the body is the stored track with its `id`, that title, description, artist and album, format `MP3`, the uploader as `owner` and that Set as `set`
- **AND** the `Location` header is `/api/tracks/{id}` with that track's id
- **AND** listing tracks returns a track with that title, description, artist and album, and format `MP3`

#### Scenario: Upload with only a file
- **WHEN** an authenticated client uploads a file named `knees-up.mp3` with no other part
- **THEN** the response status is 201 Created
- **AND** the stored track is titled "knees-up", has format `MP3` and the uploader as `owner`
- **AND** it has no description, artist, album or Set, and no Performances

#### Scenario: Upload without optional metadata
- **GIVEN** a Set exists
- **WHEN** an authenticated client uploads an mp3 file with only a title, description and `setId`
- **THEN** the response status is 201 Created
- **AND** the stored track has that title and description, and no artist or album

#### Scenario: Performances default
- **GIVEN** a Set of "Cooley's" then "The Kesh" exists
- **WHEN** an authenticated client uploads a track for it without `performances`
- **THEN** the track has two Performances, "Cooley's" at position 1 then "The Kesh" at position 2, each with start offset 0, no key and no notes

#### Scenario: Performances given
- **GIVEN** a Set of "Cooley's" then "The Kesh" exists
- **WHEN** an authenticated client uploads a track for it with `performances` giving start offset 0 and key "Em" for the first, and start offset 95.5, key "G" and notes "plays the B part twice" for the second
- **THEN** the track's Performances carry those values, in that order

#### Scenario: Created track can be fetched from its location
- **GIVEN** an authenticated client has uploaded a track
- **WHEN** the client requests the URL in the response's `Location` header
- **THEN** the response status is 200 OK and the body is the same track as the upload's response body

#### Scenario: Required part missing
- **WHEN** an authenticated client uploads a track with a title, a description and a `setId` but no `file` part
- **THEN** the response status is 400 Bad Request
- **AND** no track is stored

#### Scenario: Blank title or description
- **WHEN** an authenticated client uploads a file named `reel.mp3` with a blank `title`, a blank `description` and a blank `setId`
- **THEN** the response status is 201 Created
- **AND** the stored track is titled "reel" and has no description and no Set

#### Scenario: Long file name
- **WHEN** an authenticated client uploads a file whose name, without its extension, is 120 characters long, with no `title`
- **THEN** the response status is 201 Created
- **AND** the stored track's title is its first 80 characters

#### Scenario: Unknown Set
- **WHEN** an authenticated client uploads an mp3 file with a `setId` no Set has
- **THEN** the response status is 400 Bad Request
- **AND** no track is stored

#### Scenario: Invalid performances
- **GIVEN** a Set of two Tunes exists
- **WHEN** an authenticated client uploads a track for it with `performances` of one entry or three entries, a negative start offset, a key over 30 characters, notes over 2000 characters, or text that is not a JSON array
- **THEN** the response status is 400 Bad Request
- **AND** no track is stored

#### Scenario: Performances without a Set
- **WHEN** an authenticated client uploads an mp3 file with `performances` and no `setId`
- **THEN** the response status is 400 Bad Request
- **AND** no track is stored

### Requirement: Assign a unique identifier to each track
The system SHALL give every stored track a unique `id`, which identifies it in all other track endpoints.

#### Scenario: Two uploads with the same title
- **WHEN** a client uploads two tracks with the same title
- **THEN** listing tracks returns two tracks with different ids

### Requirement: List tracks
The system SHALL list Tracks with `GET /api/tracks` as pages, newest first (by creation time, then id). A page is
`{ items, nextCursor }`: `limit` (default 50, at most 100) sets the page size, `after` takes the `nextCursor` of the
previous page, and `nextCursor` is null on the last page. A `limit` outside 1..100 or an `after` that is not a cursor
the system issued is answered with 400. Each item has its `id`, `title`, `description`, `artist`, `album`, `format`
and `owner`.

#### Scenario: Library with tracks
- **GIVEN** two tracks have been uploaded
- **WHEN** a client requests `GET /api/tracks`
- **THEN** `items` contains both tracks with their metadata and owner, and `nextCursor` is null

#### Scenario: Empty library
- **GIVEN** no track has been uploaded
- **WHEN** a client requests `GET /api/tracks`
- **THEN** `items` is empty and `nextCursor` is null

#### Scenario: First page
- **GIVEN** 120 Tracks
- **WHEN** a client sends `GET /api/tracks`
- **THEN** `items` holds the 50 newest Tracks and `nextCursor` is not null

#### Scenario: Following the cursor
- **GIVEN** 120 Tracks
- **WHEN** a client follows `nextCursor` until it is null
- **THEN** every Track is returned exactly once, newest first, over 3 pages

#### Scenario: Tracks created in the same instant
- **GIVEN** 3 Tracks with the same creation time and a page size of 2
- **WHEN** a client follows the cursor across the page boundary
- **THEN** none is skipped or repeated

#### Scenario: A Track added between two pages
- **GIVEN** a client has the first page
- **WHEN** a Track is uploaded and the client requests the next page
- **THEN** no Track of the first page is repeated

#### Scenario: Invalid paging parameters
- **WHEN** a client sends `GET /api/tracks?limit=0`, `?limit=101` or `?after=garbage`
- **THEN** the response status is 400 Bad Request

### Requirement: Get a track by id
The system SHALL return the track with the given id as a JSON object on `GET /api/tracks/{id}`, and respond 404 Not Found when no track has that id.

#### Scenario: Existing track
- **GIVEN** a track has been uploaded
- **WHEN** a client requests `GET /api/tracks/{id}` with that track's id
- **THEN** the response status is 200 OK
- **AND** the body is that track with its metadata

#### Scenario: Unknown id
- **WHEN** a client requests `GET /api/tracks/{id}` with an id no track has
- **THEN** the response status is 404 Not Found

### Requirement: Uploading requires authentication
The system SHALL reject a track upload that carries neither a valid session nor a valid bearer token with 401 Unauthorized, without redirecting, and SHALL store nothing.

#### Scenario: Anonymous upload
- **WHEN** a client without a session or token uploads an mp3 file with a title and description
- **THEN** the response status is 401 Unauthorized and the response is not a redirect
- **AND** listing tracks returns no track with that title

### Requirement: Every track has an owner
The system SHALL record the account that uploaded a track as its owner, and SHALL include it in every track it returns as `owner`, an object with the account's `id` and `displayName` at upload time.

#### Scenario: Owner is the uploader
- **GIVEN** alice's account has id A and display name "Alice Liddell"
- **WHEN** alice uploads a track
- **THEN** that track in `GET /api/tracks` has `owner.id` A and `owner.displayName` "Alice Liddell"

#### Scenario: Owner on a single track
- **GIVEN** alice has uploaded a track
- **WHEN** a client requests `GET /api/tracks/{id}` for that track
- **THEN** the body has alice's account as `owner`

#### Scenario: Owners of different uploaders
- **GIVEN** alice and bob have each uploaded a track
- **WHEN** a client lists tracks
- **THEN** alice's track has alice as owner and bob's track has bob as owner

### Requirement: Browse tracks without logging in
The system SHALL serve `GET /api/tracks` and `GET /api/tracks/{id}` to anonymous clients exactly as to authenticated ones.

#### Scenario: Anonymous list
- **GIVEN** a track has been uploaded
- **WHEN** a client without a session or token requests `GET /api/tracks`
- **THEN** the response status is 200 OK and contains that track

#### Scenario: Anonymous get
- **GIVEN** a track has been uploaded
- **WHEN** a client without a session or token requests `GET /api/tracks/{id}` for it
- **THEN** the response status is 200 OK

### Requirement: Show who uploaded each track
The UI track list SHALL show, for each track, the display name of its owner.

#### Scenario: Uploader shown in the list
- **GIVEN** the track list contains "Knees Up" owned by "Alice Liddell"
- **WHEN** a visitor opens the tracks page
- **THEN** the "Knees Up" entry shows "Alice Liddell" as its uploader

### Requirement: Edit a track's metadata
The system SHALL replace the `title`, `description`, `artist` and `album` of the track with the given id with those of the JSON body on `PUT /api/tracks/{id}`, and respond 200 OK with the updated track. The `title` is required and must not be blank. An omitted, null or blank `description`, `artist` or `album` SHALL clear it. The track's `id`, `format`, `owner` and audio SHALL stay unchanged.

#### Scenario: Owner edits all metadata
- **GIVEN** alice has uploaded a track titled "Knees Up" with artist "Breabach"
- **WHEN** alice puts the title "Knees Up (live)", description "Recorded at Celtic Connections", artist "Breabach" and album "Live" to `/api/tracks/{id}`
- **THEN** the response status is 200 OK and the body is the track with that title, description, artist and album
- **AND** `GET /api/tracks/{id}` returns the same metadata, with the same `id`, `format` and `owner` as before

#### Scenario: Optional metadata omitted
- **GIVEN** alice has uploaded a track with a description, an artist and an album
- **WHEN** alice puts only a title to `/api/tracks/{id}`
- **THEN** the response status is 200 OK
- **AND** the track has no description, no artist and no album

#### Scenario: Audio unchanged after an edit
- **GIVEN** alice has uploaded a track with an mp3 file
- **WHEN** alice edits its metadata
- **THEN** `GET /api/tracks/{id}/play` still returns a body byte-for-byte identical to the uploaded file

#### Scenario: Required field missing or blank
- **GIVEN** alice has uploaded a track titled "Knees Up"
- **WHEN** alice puts a body with no `title` or a blank `title` to `/api/tracks/{id}`
- **THEN** the response status is 400 Bad Request
- **AND** the track is still titled "Knees Up"

#### Scenario: Edit an unknown track
- **WHEN** an authenticated client puts valid metadata to `/api/tracks/{id}` with an id no track has
- **THEN** the response status is 404 Not Found

### Requirement: Delete a track
The system SHALL remove the track with the given id, together with its stored audio, on `DELETE /api/tracks/{id}`,
and respond 204 No Content. Afterwards, the track SHALL no longer be listed, fetched or played.

#### Scenario: Owner deletes a track
- **GIVEN** alice has uploaded the tracks "Knees Up" and "Mossy Banks"
- **WHEN** alice deletes "Knees Up"
- **THEN** the response status is 204 No Content
- **AND** `GET /api/tracks` contains "Mossy Banks" and not "Knees Up"
- **AND** `GET /api/tracks/{id}` for "Knees Up" responds 404 Not Found

#### Scenario: Deleted track can no longer be played
- **GIVEN** alice has uploaded a track and then deleted it
- **WHEN** a client requests `GET /api/tracks/{id}/play` for it
- **THEN** the response status is 404 Not Found

#### Scenario: Delete an unknown track
- **WHEN** an authenticated client deletes `/api/tracks/{id}` with an id no track has
- **THEN** the response status is 404 Not Found

### Requirement: Only the owner or an administrator changes a track
The system SHALL let only the track's owner or an administrator (as defined by the `account` capability) edit or
delete a track, including its Performances. It SHALL answer any other authenticated user with 403 Forbidden, and leave
the track and its Performances unchanged. An unknown id SHALL be answered with 404 Not Found whoever asks.

#### Scenario: Another user edits a track
- **GIVEN** alice has uploaded a track titled "Knees Up"
- **WHEN** bob, who is not an administrator, puts new metadata to `/api/tracks/{id}` for it
- **THEN** the response status is 403 Forbidden
- **AND** the track is still titled "Knees Up"

#### Scenario: Another user deletes a track
- **GIVEN** alice has uploaded a track
- **WHEN** bob, who is not an administrator, deletes it
- **THEN** the response status is 403 Forbidden
- **AND** the track is still listed and can still be played

#### Scenario: Administrator edits someone else's track
- **GIVEN** alice has uploaded a track titled "Knees Up"
- **WHEN** an administrator puts the title "Knees Up (edited)" and a description to `/api/tracks/{id}`
- **THEN** the response status is 200 OK
- **AND** the track is titled "Knees Up (edited)" and its `owner` is still alice

#### Scenario: Administrator deletes someone else's track
- **GIVEN** alice has uploaded a track
- **WHEN** an administrator deletes it
- **THEN** the response status is 204 No Content
- **AND** the track is no longer listed

#### Scenario: Owner edits the performances of their track
- **GIVEN** alice has uploaded a track of a set of two tunes
- **WHEN** alice puts a key and notes for each performance to `/api/tracks/{id}`
- **THEN** the response status is 200 OK and each performance has that key and those notes

#### Scenario: Another user edits the performances of a track
- **GIVEN** alice has uploaded a track of a set of two tunes
- **WHEN** bob, who is not an administrator, puts a key for the first performance to `/api/tracks/{id}`
- **THEN** the response status is 403 Forbidden
- **AND** the first performance still has no key

#### Scenario: Administrator edits the performances of someone else's track
- **GIVEN** alice has uploaded a track of a set of two tunes
- **WHEN** an administrator puts a key for the first performance to `/api/tracks/{id}`
- **THEN** the response status is 200 OK and the first performance has that key
- **AND** the track's `owner` is still alice

### Requirement: Changing a track requires authentication
The system SHALL reject an edit or a deletion that carries neither a valid session nor a valid bearer token with 401
Unauthorized, without redirecting, and SHALL leave the track unchanged.

#### Scenario: Anonymous edit
- **GIVEN** alice has uploaded a track titled "Knees Up"
- **WHEN** a client without a session or token puts new metadata to `/api/tracks/{id}` for it
- **THEN** the response status is 401 Unauthorized and the response is not a redirect
- **AND** the track is still titled "Knees Up"

#### Scenario: Anonymous delete
- **GIVEN** alice has uploaded a track
- **WHEN** a client without a session or token deletes it
- **THEN** the response status is 401 Unauthorized and the response is not a redirect
- **AND** the track is still listed

### Requirement: Edit and delete own tracks from the UI
The UI track list SHALL offer "Edit" and "Delete" for the tracks the logged-in user may change: their own tracks, or
every track for an administrator. They SHALL be items of a menu opened by one button on the card, "Delete" last and in
the danger colour, instead of always-visible buttons. The menu button SHALL be named after its track, SHALL be
operable by keyboard, and its items SHALL keep the accessible names "edit track {title}" and "delete track {title}".
Anonymous visitors and users who may not change a track SHALL see no such button.

#### Scenario: Controls on own tracks only
- **GIVEN** the track list contains "Knees Up" owned by alice and "Mossy Banks" owned by bob
- **AND** alice, who is not an administrator, is logged in
- **WHEN** alice opens the tracks page
- **THEN** "Knees Up" has an actions menu offering "Edit" and "Delete"
- **AND** "Mossy Banks" has no actions menu

#### Scenario: Administrator sees controls on every track
- **GIVEN** the track list contains tracks owned by alice and by bob
- **AND** an administrator is logged in
- **WHEN** the administrator opens the tracks page
- **THEN** every track has an actions menu offering "Edit" and "Delete"

#### Scenario: No controls for anonymous visitors
- **GIVEN** nobody is logged in
- **WHEN** a visitor opens the tracks page
- **THEN** no track has an actions menu

#### Scenario: Menu order and keyboard
- **GIVEN** alice is logged in and the list shows her track "Knees Up"
- **WHEN** she opens its actions menu with the keyboard
- **THEN** "Edit" is focused first, "Delete" is last and shown in the danger colour
- **AND** Escape closes the menu and returns focus to its button

### Requirement: Edit a track from the UI
Activating "Edit" on a track SHALL open a drawer with its title, description, Artist and Album, of which only the title is required. Saving SHALL send the edit with the CSRF token and show the updated track in the list as soon as the server accepts it. Cancelling SHALL leave the track unchanged. A rejected edit SHALL show an error and keep the track as it was.

#### Scenario: Save an edit
- **GIVEN** alice is logged in and the list shows her track "Knees Up"
- **WHEN** alice activates "Edit" on it, changes the title to "Knees Up (live)" and saves
- **THEN** the browser sends `PUT /api/tracks/{id}` with the new metadata and the `X-XSRF-TOKEN` header
- **AND** the list shows "Knees Up (live)" in place of "Knees Up"

#### Scenario: Save an edit with the description emptied
- **GIVEN** alice is editing her track "Knees Up", which has a description
- **WHEN** alice empties the description and saves
- **THEN** the browser sends the edit and the list shows the track without a description

#### Scenario: Cancel an edit
- **GIVEN** alice is editing her track "Knees Up"
- **WHEN** alice changes the title and cancels
- **THEN** no request is sent and the list still shows "Knees Up"

#### Scenario: Edit rejected
- **GIVEN** alice is editing her track "Knees Up"
- **WHEN** alice saves and the server answers 403 Forbidden
- **THEN** an error message is shown
- **AND** the list still shows "Knees Up"

### Requirement: Delete a track from the UI
Activating "Delete" on a track SHALL ask for confirmation. Once confirmed, the UI SHALL send the deletion with the
CSRF token and remove the track from the list as soon as the server accepts it. Declining SHALL send nothing. A
rejected deletion SHALL show an error and keep the track in the list.

#### Scenario: Confirm a deletion
- **GIVEN** alice is logged in and the list shows her track "Knees Up"
- **WHEN** alice activates "Delete" on it and confirms
- **THEN** the browser sends `DELETE /api/tracks/{id}` with the `X-XSRF-TOKEN` header
- **AND** "Knees Up" disappears from the list

#### Scenario: Decline a deletion
- **GIVEN** alice is logged in and the list shows her track "Knees Up"
- **WHEN** alice activates "Delete" on it and declines the confirmation
- **THEN** no request is sent and the list still shows "Knees Up"

#### Scenario: Deletion rejected
- **GIVEN** alice is logged in and the list shows her track "Knees Up"
- **WHEN** alice confirms its deletion and the server answers 403 Forbidden
- **THEN** an error message is shown
- **AND** the list still shows "Knees Up"

### Requirement: Accepted audio formats
The system SHALL accept uploads whose file name ends in `.mp3`, `.m4a`, `.ogg`, `.flac`, `.wav` or `.wma`, case-insensitively, and store the track with format `MP3`, `M4A`, `OGG`, `FLAC`, `WAV` or `WMA` respectively. It SHALL refuse any other file with 415 Unsupported Media Type and store neither a track nor audio. The upload form SHALL offer and accept the same formats, and refuse any other file before sending it.

#### Scenario: Upload each supported format
- **WHEN** an authenticated client uploads a file named `tune.mp3`, `tune.m4a`, `tune.ogg`, `tune.flac`, `tune.wav` or `tune.wma` with a title and description
- **THEN** the response status is 201 Created
- **AND** the stored track's format is `MP3`, `M4A`, `OGG`, `FLAC`, `WAV` or `WMA` respectively

#### Scenario: Extension in upper case
- **WHEN** an authenticated client uploads a file named `TUNE.FLAC` or `TUNE.WMA` with a title and description
- **THEN** the response status is 201 Created and the stored track's format is `FLAC` or `WMA` respectively

#### Scenario: Unsupported file
- **WHEN** an authenticated client uploads a file named `notes.txt`, or a file name without an extension, with a title and description
- **THEN** the response status is 415 Unsupported Media Type
- **AND** listing tracks returns no track with that title

#### Scenario: A WMA file is chosen in the upload form
- **GIVEN** an authenticated user is on the upload form
- **WHEN** they choose a file named `tune.wma`
- **THEN** the form does not refuse the file
- **AND** submitting the form with a title, description and set uploads the track

#### Scenario: A WMA track appears in the list
- **GIVEN** a track was uploaded with a WMA file
- **WHEN** a client lists tracks
- **THEN** the track is listed with format `WMA`

### Requirement: Upload size limit
The system SHALL refuse an upload whose audio file is larger than 100 MB (104,857,600 bytes) with 413 Content Too Large, and store neither a track nor audio. A file of exactly 100 MB SHALL be accepted.

#### Scenario: File over the limit
- **WHEN** an authenticated client uploads an mp3 file of 104,857,601 bytes with a title and description
- **THEN** the response status is 413 Content Too Large
- **AND** listing tracks returns no track with that title

#### Scenario: File at the limit
- **WHEN** an authenticated client uploads an mp3 file of 104,857,600 bytes with a title and description
- **THEN** the response status is 201 Created

### Requirement: A failed upload leaves nothing behind
When an upload is refused, fails while the audio is being stored, or is aborted by the client before it completes, the system SHALL store neither the track nor any of its audio, and SHALL not report the track as new to other parts of the system, such as search.

#### Scenario: Client aborts during the upload
- **GIVEN** an authenticated client has started uploading an mp3 file with the title "Half Way"
- **WHEN** the client closes the connection before the whole file has been sent
- **THEN** listing tracks returns no track titled "Half Way"
- **AND** no audio from that upload remains stored
- **AND** searching for "Half Way" returns no track, also after 5 seconds

#### Scenario: Storing the audio fails
- **GIVEN** storing audio fails for an upload titled "Broken"
- **WHEN** an authenticated client uploads an mp3 file titled "Broken"
- **THEN** the response has an error status
- **AND** listing tracks returns no track titled "Broken" and no audio from that upload remains stored

### Requirement: Upload link on the tracks page
The tracks page SHALL show logged-in users an "Upload" link to the upload page `/tracks/upload`, and SHALL show anonymous visitors a "Log in to upload" link to the login page instead.

#### Scenario: Logged-in user
- **GIVEN** alice is logged in
- **WHEN** alice opens the tracks page
- **THEN** an "Upload" link to `/tracks/upload` is shown

#### Scenario: Anonymous visitor
- **GIVEN** nobody is logged in
- **WHEN** a visitor opens the tracks page
- **THEN** no "Upload" link is shown and a "Log in to upload" link is shown

#### Scenario: Anonymous visitor opens the upload page
- **GIVEN** nobody is logged in
- **WHEN** a visitor opens `/tracks/upload` directly
- **THEN** no upload form is shown and a "Log in to upload" link is shown

### Requirement: Upload a track from the UI
The upload page SHALL show a form that asks for the audio file first, which is the only required field, followed by an optional title, description, artist, album and Set; the file picker SHALL offer the accepted formats, and the form SHALL say that Tune Lad fills in what it can from the file. The Set field SHALL default to "No set yet" and let the Account choose an existing Set from a list of Sets (named by their Tunes) or build a new one by searching Tunes, adding, reordering and removing them. For each Tune of a chosen Set the form SHALL show optional fields for the Performance's start offset, key and notes. Submitting SHALL create the Set when it is a new one, then send the multipart upload with the fields that are filled in, its `setId` and `performances` when there is a Set, and the CSRF token. Once the server accepts it, the UI SHALL go to the tracks page and show the new track at once.

#### Scenario: Successful upload
- **GIVEN** alice is logged in and on the upload page, and the Set "Cooley's, The Kesh" exists
- **WHEN** alice fills in the title "Knees Up" and a description, chooses the Set "Cooley's, The Kesh" and the file `knees-up.mp3`, enters the key "Em" for "Cooley's" and submits
- **THEN** the browser sends `POST /api/tracks` with the title, description, `setId`, `performances` and file, and the `X-XSRF-TOKEN` header
- **AND** after the server answers 201 Created, the tracks page is shown and lists "Knees Up", even if search does not return it yet

#### Scenario: Upload with only a file
- **GIVEN** alice is on the upload page
- **WHEN** alice chooses the file `knees-up.mp3` and submits without filling in anything else
- **THEN** the browser sends `POST /api/tracks` with the file and no other part, and the `X-XSRF-TOKEN` header
- **AND** after the server answers 201 Created, the tracks page is shown and lists the track returned by the server

#### Scenario: Upload with a new Set
- **GIVEN** alice is on the upload page
- **WHEN** alice builds the Set "Cooley's, The Kesh" from Tune search, chooses a file and submits
- **THEN** the browser sends `POST /api/sets` with those Tune ids in order, then `POST /api/tracks` with the returned Set's id

#### Scenario: Performance fields follow the Set
- **GIVEN** alice is on the upload page
- **WHEN** alice chooses a Set of two Tunes
- **THEN** one group of Performance fields is shown for each Tune, labelled with its name, in Set order
- **AND** choosing "No set yet" again hides them

#### Scenario: Only the file is marked required
- **GIVEN** alice is on the upload page
- **THEN** the audio file field is marked required, and the title, description, artist, album and Set fields are labelled optional
- **AND** a sentence says that Tune Lad fills in what it can from the file

#### Scenario: Required field left empty
- **GIVEN** alice is on the upload page
- **WHEN** alice submits the form without a file
- **THEN** no request is sent and the form shows that the file is missing

### Requirement: Upload progress and cancel in the UI
While a file uploads, the upload page SHALL show the share of the file sent so far as a progress bar, prevent a second submission, and offer a "Cancel" control. Cancelling SHALL abort the request and return to the form with its fields and file kept.

#### Scenario: Progress shown
- **GIVEN** alice has submitted an upload
- **WHEN** part of the file has been sent
- **THEN** a progress bar shows the share sent so far
- **AND** the submit control is disabled

#### Scenario: Cancel an upload
- **GIVEN** alice's upload is in progress
- **WHEN** alice activates "Cancel"
- **THEN** the request is aborted and the page says that the upload was cancelled
- **AND** the form still holds alice's title, description, artist, album and chosen file

### Requirement: Failed upload handling in the UI
When an upload fails, the upload page SHALL show a message that says why and keep every field and the chosen file, so that submitting again retries the same upload. Before sending, the page SHALL refuse a file over 100 MB or of an unsupported format with the same message the server's refusal would show.

#### Scenario: Server refuses the upload
- **GIVEN** alice has chosen a file and filled in what she wants
- **WHEN** the server answers 413, 415, 400, 401, 403 or another error status, or the connection fails
- **THEN** the page shows the message for that case: file too large (stating the 100 MB limit), unsupported format (listing mp3, m4a, ogg, flac, wav and wma), a set or performances that do not fit, session expired with a link to log in again, not allowed, or a server or connection error inviting a retry
- **AND** the form still holds alice's fields and chosen file

#### Scenario: Retry after a failure
- **GIVEN** alice's upload failed with a connection error and the form still holds her input
- **WHEN** alice submits again and the server answers 201 Created
- **THEN** the tracks page is shown and lists the new track

#### Scenario: File refused before sending
- **GIVEN** alice is on the upload page
- **WHEN** alice chooses a file larger than 100 MB, or a file whose name does not end in a supported extension, and submits
- **THEN** no request is sent
- **AND** the page shows the file too large or unsupported format message

### Requirement: The tracks list shows other users' changes without a reload
While the tracks page is open, the UI SHALL show uploads, edits and deletions made by other users once they are
searchable, without a reload and without any action by the visitor, whether the visitor is logged in or not.

#### Scenario: Another user uploads a track
- **GIVEN** an anonymous visitor has the tracks page open
- **WHEN** bob uploads a track titled "Mossy Banks"
- **THEN** "Mossy Banks" appears in the visitor's list within 5 seconds of becoming searchable

#### Scenario: Another user edits a track
- **GIVEN** alice has the tracks page open showing "Mossy Banks"
- **WHEN** bob renames it to "Mossy Banks (live)"
- **THEN** alice's list shows the new title

#### Scenario: Another user deletes a track
- **GIVEN** alice has the tracks page open showing "Mossy Banks"
- **WHEN** bob deletes it
- **THEN** "Mossy Banks" disappears from alice's list

### Requirement: The user's own changes are not shown twice
A track the visitor uploaded, edited or deleted themselves SHALL appear in the list exactly once, in its final state,
whether the list was updated by the visitor's own action or by the live update that follows it.

#### Scenario: Own upload
- **GIVEN** alice is on the tracks page
- **WHEN** she uploads "Knees Up" and the live update for it arrives
- **THEN** the list contains "Knees Up" exactly once

#### Scenario: Own delete
- **GIVEN** alice is on the tracks page showing her track "Knees Up"
- **WHEN** she deletes it and the live update for it arrives
- **THEN** the list does not contain "Knees Up" and shows no error

### Requirement: An Artist is a shared record matched by name
The system SHALL give a Track that names an artist an Artist shared by every Track naming the same artist. Names SHALL match ignoring case and surrounding whitespace. The first Track to use a name SHALL create the Artist with that name, spelled as given after trimming, and later Tracks SHALL reuse it.

#### Scenario: First use creates the Artist
- **GIVEN** no Track names the artist "Altan"
- **WHEN** an authenticated client uploads a track with the artist "Altan"
- **THEN** the stored track's `artist` is "Altan"

#### Scenario: Same name reuses the Artist
- **GIVEN** a track has been uploaded with the artist "Altan"
- **WHEN** an authenticated client uploads a second track with the artist "Altan"
- **THEN** both tracks have the artist "Altan"
- **AND** the system holds one Artist named "Altan"

#### Scenario: Name matches ignoring case and whitespace
- **GIVEN** a track has been uploaded with the artist "Altan"
- **WHEN** an authenticated client uploads a track with the artist "  altan "
- **THEN** the new track's `artist` is "Altan"
- **AND** the system still holds one Artist named "Altan"

#### Scenario: Different names are different Artists
- **WHEN** tracks are uploaded with the artists "Altan" and "Dervish"
- **THEN** the system holds two Artists

#### Scenario: Blank artist means no Artist
- **WHEN** an authenticated client uploads a track with a blank `artist`, or with none
- **THEN** the stored track has no artist
- **AND** no Artist is created

### Requirement: Editing a track's artist uses the shared Artist
The system SHALL resolve the artist of an edited Track the same way as on upload: reuse the Artist matching the name, create it on first use, or remove the Track's Artist when the name is blank.

#### Scenario: Edit to an existing Artist's name
- **GIVEN** a track by "Altan" and another track by "Dervish"
- **WHEN** the owner of the second track edits its artist to "altan"
- **THEN** the edited track's `artist` is "Altan"
- **AND** the system holds Artists "Altan" and "Dervish"

#### Scenario: Edit to a new name
- **WHEN** the owner of a track edits its artist to a name no Track uses
- **THEN** the track's `artist` is that name

#### Scenario: Clear the artist
- **WHEN** the owner of a track by "Altan" edits its artist to blank
- **THEN** the track has no artist
- **AND** other tracks by "Altan" keep it

### Requirement: Existing tracks keep their artist
The system SHALL keep the artist name of every track stored before Artists existed, and SHALL share one Artist between the tracks whose names match.

#### Scenario: Migration of existing tracks
- **GIVEN** stored tracks with the artist names "Altan", "altan" and "Dervish"
- **WHEN** the system starts on the new version
- **THEN** each track still returns its artist, and the "Altan" and "altan" tracks return the same name

### Requirement: A track shows its Set and Performances
Every track the API returns (`GET /api/tracks`, `GET /api/tracks/{id}` and the responses of upload and edit) SHALL include `set`, the Set it records with its
Tunes in order, and `performances`, one object per Tune of that Set, in order, with `position` (from 1), `tuneId`, `tuneName`, `danceType`, `startOffsetSeconds`,
`key` and `notes`. A track stored before Sets existed SHALL have no `set` and an empty `performances`, and stay listed, playable and editable. The UI track page
SHALL show the Set's Tunes with their Performances' start offsets, keys and notes.

#### Scenario: Track with a Set
- **GIVEN** alice uploaded a track for the Set of "Cooley's" then "The Kesh"
- **WHEN** a client requests `GET /api/tracks/{id}`
- **THEN** `set` lists "Cooley's" then "The Kesh"
- **AND** `performances` has two entries whose `tuneName` are "Cooley's" and "The Kesh" and whose `danceType` are those of the Tunes

#### Scenario: Track from before Sets
- **GIVEN** a track was stored before Sets existed
- **WHEN** a client requests it
- **THEN** it has no `set`, `performances` is empty, and `GET /api/tracks/{id}/play` still returns its audio

#### Scenario: Tune renamed
- **GIVEN** a track has a Performance of the Tune "Cooley's"
- **WHEN** the Tune is renamed and a client requests the track
- **THEN** the Performance shows the new name

#### Scenario: Performances on the track page
- **GIVEN** a track whose second Performance has start offset 95.5, key "G" and notes "plays the B part twice"
- **WHEN** a visitor opens the track page
- **THEN** the page lists the Tunes in order, and shows 1:35 as that Performance's start, its key and its notes

### Requirement: Edit a track's Performances
`PUT /api/tracks/{id}` SHALL accept an optional `performances` array in its JSON body, with one object per Performance in position order, each with
`startOffsetSeconds`, `key` and `notes` under the same limits as at upload, and SHALL replace those values on the track's Performances. An omitted or null
`performances` SHALL leave them unchanged. The track's Set and the Tunes and order of its Performances SHALL stay unchanged. The rules of
"Only the owner or an administrator changes a track" apply. A track without a Set accepts only an omitted or empty `performances`.

#### Scenario: Owner edits a Performance
- **GIVEN** alice uploaded a track for the Set of "Cooley's" then "The Kesh"
- **WHEN** alice puts the same metadata and `performances` giving the second the key "Am" and start offset 120
- **THEN** the response status is 200 OK and the second Performance has key "Am" and start offset 120
- **AND** the Set and the order of the Performances are as before

#### Scenario: Performances omitted
- **GIVEN** a track has a Performance with key "Em"
- **WHEN** its owner puts new metadata without `performances`
- **THEN** the Performance still has key "Em"

#### Scenario: Wrong number of Performances or invalid values
- **GIVEN** a track of a Set of two Tunes
- **WHEN** its owner puts `performances` with one entry, three entries, a negative start offset, a key over 30 characters or notes over 2000 characters
- **THEN** the response status is 400 Bad Request and the Performances are unchanged

#### Scenario: Not the owner
- **GIVEN** alice uploaded a track and bob is neither an administrator nor its owner
- **WHEN** bob puts `performances` to it
- **THEN** the response status is 403 Forbidden and the Performances are unchanged

### Requirement: Deleting a track deletes its Performances
Deleting a track SHALL delete its Performances, and SHALL remove the track from every Playlist and Favourite as before. The Set and the Tunes SHALL stay.

#### Scenario: Delete a track with Performances
- **GIVEN** a track of the Set "Cooley's, The Kesh" is in bob's Playlist and Favourites
- **WHEN** its owner deletes it
- **THEN** the response status is 204 No Content
- **AND** its Performances no longer exist, the track is in no Playlist and no Favourite, and the Set and its Tunes still exist

### Requirement: A Performance carries a Transcription
The system SHALL let a Performance hold an optional Transcription, ABC notation of at most 20000 characters, returned as `abc` on every Performance of a Track and `null` when it has none. `PUT /api/tracks/{id}` SHALL replace each Performance's `abc` together with its start offset, key and notes: an omitted or blank `abc` clears it, and one over the limit SHALL answer 400 Bad Request and change nothing.

#### Scenario: Write a Transcription
- **GIVEN** alice has uploaded a Track of the Set "The Kesh"
- **WHEN** alice puts a Performance with `abc` "X:1\nK:G\nGABc|" to `/api/tracks/{id}`
- **THEN** the response status is 200 OK and the Performance has that `abc`
- **AND** `GET /api/tracks/{id}` returns the same `abc`

#### Scenario: Clear a Transcription
- **GIVEN** a Performance has a Transcription
- **WHEN** alice puts the Performance without `abc`
- **THEN** the Performance's `abc` is null

#### Scenario: Transcription too long
- **WHEN** alice puts a Performance with an `abc` of 20001 characters
- **THEN** the response status is 400 Bad Request
- **AND** the Performance keeps its previous `abc`

### Requirement: List the Performances of a Tune
The system SHALL answer `GET /api/tunes/{id}/performances`, to anonymous clients too, with every Performance of that Tune across Tracks, each with its Track id and title, the Track's Artist, `position`, `key`, `notes` and `abc`, ordered by Track title. A Tune with no Performance SHALL answer 200 OK with an empty list.

#### Scenario: Performances across Tracks
- **GIVEN** two Tracks each contain the Tune "The Kesh"
- **WHEN** a client requests `GET /api/tunes/{id}/performances`
- **THEN** the body has two Performances, one per Track, with their Track titles

#### Scenario: Tune never recorded
- **WHEN** a client requests the Performances of a Tune no Track contains
- **THEN** the response status is 200 OK and the list is empty

### Requirement: Performance shows its Identification state
Every Performance in a track's JSON SHALL carry `identification`, one of `pending`, `identified`, `nothing_found` or `corrected`, written in lowercase. Performances created at upload start as `pending`; Performances stored before Identification existed are `corrected`.

#### Scenario: New track
- **WHEN** an authenticated client uploads a track for a Set
- **THEN** each Performance in the response has `identification` `pending`

### Requirement: Editing a Performance marks it corrected
Changing a Performance's start offset, key, notes or Transcription through the track edit endpoint SHALL set its state to `corrected`. Saving it with unchanged values SHALL leave the state as it was.

#### Scenario: Key edited
- **GIVEN** a Performance in the state `identified` with key "G"
- **WHEN** its Owner updates the key to "Em"
- **THEN** the Performance has key "Em" and the state `corrected`

#### Scenario: Saved unchanged
- **GIVEN** a Performance in the state `identified`
- **WHEN** its Owner saves the track with the same values
- **THEN** the state is still `identified`

### Requirement: A track may have no Set
The system SHALL treat a track without a Set like any other track: it is listed, fetched, edited, played (when it has audio) and deleted as usual, its `set` is absent and its `performances` is empty, except that a Catalogue Track whose entries are not all resolved keeps its Performances. It MAY be given a Set by Identification, once, after which it is a track with a Set. The UI SHALL show a track without a Set with no Tunes section, and a track that is given a Set shows it and its Performances once it is fetched again, without a reload of the page.

#### Scenario: Fetch a track without a Set
- **GIVEN** a track was uploaded with only a file
- **WHEN** a client requests `GET /api/tracks/{id}`
- **THEN** the response status is 200 OK, the body has no `set` and its `performances` is empty

#### Scenario: Play, edit and delete a track without a Set
- **GIVEN** alice uploaded a track with only a file
- **WHEN** a client plays it and alice edits its title and then deletes it
- **THEN** each request succeeds as for a track with a Set

#### Scenario: A track without a Set in the list
- **GIVEN** the tracks page lists a track that has no Set, no description and no artist
- **WHEN** the track's details are opened
- **THEN** no Tunes section and no empty artist, album or description lines are shown

#### Scenario: A Set arrives while the details are open
- **GIVEN** the tracks page shows the open details of a track without a Set
- **WHEN** Identification gives the track the Set of "Cooley's" then "The Kesh"
- **THEN** the details show a Tunes section with those two Tunes and their start offsets, without a reload

#### Scenario: A Set is given once
- **GIVEN** a track that Identification gave the Set of "Cooley's"
- **WHEN** a later analysis recognises "The Kesh"
- **THEN** the track keeps the Set of "Cooley's" and its Performances

### Requirement: An Artist is a Musician, a Band or unclassified
The system SHALL give every Artist a `kind` that is `musician`, `band` or absent (unclassified). An Artist created from a Track's `artist` name, or existing before this requirement, SHALL be unclassified. Any authenticated Account SHALL be able to set an Artist's kind with `PUT /api/artists/{id}` (body `{ "kind": "musician" | "band" | null }`), responding 200 with the Artist, or 404 when it does not exist. An unauthenticated request SHALL get 401. An Artist that has members SHALL NOT be changed to `musician` or to unclassified: the response SHALL be 409 Conflict.

#### Scenario: Classify as a Band
- **GIVEN** an unclassified Artist "Altan"
- **WHEN** an authenticated client sets its kind to `band`
- **THEN** the response is 200 and the Artist has kind `band`

#### Scenario: Unknown Artist
- **WHEN** an authenticated client sets the kind of an Artist id that does not exist
- **THEN** the response is 404

#### Scenario: Unauthenticated
- **WHEN** a client without credentials sets an Artist's kind
- **THEN** the response is 401

#### Scenario: Band with members cannot become a Musician
- **GIVEN** a Band with one member
- **WHEN** an authenticated client sets its kind to `musician`
- **THEN** the response is 409 and the kind is unchanged

### Requirement: A Band has Musicians as members
The system SHALL let any authenticated Account replace the members of a Band with `PUT /api/artists/{id}/members` (body `{ "members": ["<name>", ...] }`). Each name SHALL resolve like an Artist name (matched ignoring case and surrounding whitespace, created on first use) and the resolved Artist SHALL become, or stay, a Musician. A name that matches an Artist that is a Band SHALL be rejected with 409. Blank names are ignored and duplicates count once; the Band's own name is rejected with 400. Only a Band has members: the request on a Musician or unclassified Artist SHALL be 409. `GET /api/artists/{id}` SHALL return the Artist with its `kind` and, for a Band, its `members` (id and name each), ordered by name. A Musician SHALL list the Bands it belongs to as `bands`.

#### Scenario: Add members by name
- **GIVEN** a Band "Altan" and no Artist "Mairéad Ní Mhaonaigh"
- **WHEN** an authenticated client sets its members to ["Mairéad Ní Mhaonaigh"]
- **THEN** the Artist "Mairéad Ní Mhaonaigh" exists with kind `musician`
- **AND** fetching "Altan" lists it as a member

#### Scenario: Existing unclassified Artist becomes a Musician
- **GIVEN** an unclassified Artist "Paul Brock" and a Band "Dervish"
- **WHEN** an authenticated client sets the members of "Dervish" to ["  paul brock "]
- **THEN** "Paul Brock" has kind `musician` and is the only member

#### Scenario: Replacing members
- **GIVEN** a Band with members "A" and "B"
- **WHEN** an authenticated client sets its members to ["B", "C"]
- **THEN** its members are "B" and "C"; "A" remains a Musician

#### Scenario: A Band cannot be a member
- **GIVEN** two Bands "Altan" and "Dervish"
- **WHEN** an authenticated client sets the members of "Altan" to ["Dervish"]
- **THEN** the response is 409 and the members are unchanged

#### Scenario: Members of a non-Band
- **GIVEN** a Musician
- **WHEN** an authenticated client sets its members
- **THEN** the response is 409

#### Scenario: A Musician lists its Bands
- **GIVEN** "Paul Brock" is a member of "Dervish"
- **WHEN** a client fetches "Paul Brock"
- **THEN** `bands` contains "Dervish"

### Requirement: A Performance exposes its Artist
Each `TunePerformance` returned by `GET /api/tunes/{id}/performances` SHALL carry `artistId` and `artistKind` of its Track's Artist, both absent when the Track has no Artist, in addition to the existing `artist` name.

#### Scenario: Performance of a Band's Track
- **GIVEN** a Track by the Band "Altan" with a Performance of "The Kesh"
- **WHEN** a client lists the performances of "The Kesh"
- **THEN** the entry has `artist` "Altan", that Artist's `artistId` and `artistKind` `band`

### Requirement: An Album groups Tracks by one Artist
The system SHALL store Albums, each with a title, one Artist, an optional cover and an optional release date, and SHALL let
an authenticated Account create one by hand with `POST /api/albums`, read one with `GET /api/albums/{id}` (listing its
Tracks in order) and list Albums with `GET /api/albums`, without authentication. A title SHALL NOT be blank.

#### Scenario: Create an Album by hand
- **WHEN** alice sends `POST /api/albums` with title "At the End of the Day" and Artist "Dervish"
- **THEN** the response status is 201 Created and `GET /api/albums/{id}` returns it with no Tracks

#### Scenario: Blank title
- **WHEN** alice sends `POST /api/albums` with a blank title
- **THEN** the response status is 400 Bad Request

### Requirement: A Catalogue Track has no audio yet
The system SHALL support Tracks that have no audio, called Catalogue Tracks, with a place on an Album. A Catalogue Track
SHALL be listed and fetched with `catalogue` true, SHALL have no audio stream (`GET /api/tracks/{id}/audio` answers 404),
and the UI SHALL show it with the text "No audio yet" and no player.

#### Scenario: Fetch a Catalogue Track
- **GIVEN** an Album has a Catalogue Track "Cooley's"
- **WHEN** a client requests `GET /api/tracks/{id}`
- **THEN** the response status is 200 OK with `catalogue` true and its Album

#### Scenario: No audio to play
- **WHEN** a client requests `GET /api/tracks/{id}/audio` of a Catalogue Track
- **THEN** the response status is 404 Not Found

### Requirement: Import Albums from thesession.org recordings
The system SHALL let an Administrator start an import with `POST /api/albums/import-dump`, which downloads `json/recordings.json`
from adactio/TheSession-data at run time and answers 202 Accepted. For each recording it SHALL create the Album (matched by
Artist and title ignoring case) with one Catalogue Track per track, and one Performance per listed tune in order. The Artist
SHALL be found or created unclassified. A tune whose thesession.org id is in the Tune catalogue SHALL resolve to that Tune;
otherwise the Performance SHALL be unresolved and keep the listed name. A Track SHALL get a Set only when all its
Performances resolve. A rerun SHALL add only what is missing and leave existing Albums and Tracks unchanged. A
non-Administrator gets 403, an unauthenticated request 401, and a request while an import runs 409. `GET
/api/albums/import-dump` SHALL return the state (`idle`, `running`, `done`, `failed`), the counts of Albums and Tracks
created and rows skipped, and the reason when failed.

#### Scenario: Import a recording whose Tunes are all known
- **GIVEN** the dump lists Dervish's "At the End of the Day" with a track of tunes 27 and 28, both in the catalogue
- **WHEN** an Administrator starts the import and it finishes
- **THEN** the Album exists by Dervish, an unclassified Artist, with one Catalogue Track whose two Performances are resolved and whose Set holds those Tunes

#### Scenario: An unknown Tune leaves the Track without a Set
- **GIVEN** a track lists tune 27 and a tune 999999 that is not in the catalogue
- **WHEN** the import finishes
- **THEN** the Catalogue Track has two Performances, the second unresolved with its listed name, and no Set

#### Scenario: Run again
- **GIVEN** an import has finished
- **WHEN** an Administrator starts it again
- **THEN** no Album or Track is created twice

#### Scenario: Not an Administrator
- **WHEN** alice, who is not an Administrator, sends `POST /api/albums/import-dump`
- **THEN** the response status is 403 Forbidden

#### Scenario: Download fails
- **GIVEN** the dump cannot be downloaded
- **WHEN** an Administrator starts the import
- **THEN** the state becomes `failed` with a reason and the Albums already created are kept

### Requirement: A Performance may be unresolved
The system SHALL allow a Performance with no Tune, carrying only the listed tune name, its position and no Transcription.
An unresolved Performance SHALL be exposed with its `listedName` and no `tune`, and SHALL NOT appear in a Tune's
Performances.

#### Scenario: Unresolved Performance in a Track
- **GIVEN** a Catalogue Track with an unresolved Performance listed as "The Silver Spear"
- **WHEN** a client requests `GET /api/tracks/{id}`
- **THEN** that Performance has `listedName` "The Silver Spear" and no `tune`

### Requirement: Attach uploaded audio to a Catalogue Track
The system SHALL let an authenticated Account attach an audio file to a Catalogue Track with `POST
/api/tracks/{id}/audio`, which stores the file under the same format and size rules as an upload, makes the Account its
Owner and turns it into an ordinary Track keeping its Album and Performances. Attaching to a Track that already has audio
SHALL answer 409 Conflict. An upload MAY name a Catalogue Track in `catalogueTrackId` to attach directly instead of creating a
new Track.

#### Scenario: Attach audio
- **GIVEN** a Catalogue Track "Cooley's"
- **WHEN** alice sends `POST /api/tracks/{id}/audio` with an mp3
- **THEN** the response status is 200 OK, the Track is no longer `catalogue`, plays, and alice is its Owner

#### Scenario: Already has audio
- **WHEN** alice attaches audio to a Track that has audio
- **THEN** the response status is 409 Conflict

#### Scenario: Choose a Catalogue Track at upload
- **WHEN** alice uploads an mp3 with `catalogueTrackId` of a Catalogue Track
- **THEN** no new Track is created and the Catalogue Track has the audio

### Requirement: Suggest a Catalogue Track for uploaded audio
The system SHALL let a client read `GET /api/tracks/{id}/catalogue-suggestions`, listing Catalogue Tracks of the same Artist
whose title matches the Track's ignoring case, punctuation and surrounding whitespace. The UI SHALL show them after an
upload, with an accept action that attaches the uploaded audio to the chosen one; ignoring the suggestion keeps the upload
as a separate Track.

#### Scenario: A match is suggested
- **GIVEN** a Catalogue Track "Cooley's" by Dervish and alice uploads a Track "cooley's" by Dervish
- **WHEN** a client requests its suggestions
- **THEN** the Catalogue Track is listed

#### Scenario: Accept in the UI
- **GIVEN** the upload page shows the suggestion
- **WHEN** alice accepts it
- **THEN** the audio is attached to the Catalogue Track and the separate uploaded Track is gone

### Requirement: Albums pages
The UI SHALL provide an Albums page showing Albums as a cover grid and an Album page listing its Tracks in order, each marked "No audio yet" when it is a Catalogue Track and linking to its Tunes. Both SHALL be reachable by keyboard and update on Live updates.

#### Scenario: Browse an Album
- **WHEN** the Album page of "At the End of the Day" is opened
- **THEN** its Tracks are listed in order, those without audio marked "No audio yet"

### Requirement: Tracks page loads a page at a time
The Tracks page SHALL load its list a page at a time: it loads the next page when the end of the list scrolls into
view and always offers a *Load more* button while more pages exist. A live update of Tracks reloads the pages already
loaded and keeps the scroll position.

#### Scenario: Load more
- **GIVEN** more Tracks than one page
- **WHEN** a visitor activates *Load more*
- **THEN** the next Tracks are appended and the button disappears after the last page

#### Scenario: Live update keeps the position
- **GIVEN** a visitor scrolled through 3 pages
- **WHEN** a live event announces a change to Tracks
- **THEN** the loaded Tracks refresh and the scroll position is unchanged

### Requirement: A Track's Tunes link to their Tune page
In a Track's details, the Tunes section SHALL link each resolved Performance to `/tunes/{id}` of its Tune. An unresolved Performance
SHALL stay plain text showing its listed name, with a muted "not in the catalogue" hint. The links SHALL be keyboard accessible and use
the theme tokens.

#### Scenario: A resolved Performance
- **GIVEN** the details of a Track show the Performance of "Cooley's", resolved to a Tune
- **WHEN** a visitor follows the "Cooley's" link
- **THEN** the browser goes to the page of that Tune

#### Scenario: An unresolved Performance
- **GIVEN** the details of a Track show a Performance listed as "The Mystery Reel" that belongs to no Tune
- **WHEN** the details are opened
- **THEN** "The Mystery Reel" is plain text, not a link, followed by a "not in the catalogue" hint

### Requirement: List Albums as pages
`GET /api/albums` SHALL answer pages ordered by title, then id: `{ items, nextCursor }`, with `limit` (default 50, at most 100) and
`after` (the previous `nextCursor`), `nextCursor` null on the last page. A `limit` outside 1..100 or an `after` that is not a cursor the
system issued is answered with 400. Each item is an Album without its Tracks. Listing stays open without authentication.

#### Scenario: First page
- **GIVEN** 120 Albums
- **WHEN** a client sends `GET /api/albums`
- **THEN** `items` holds the first 50 Albums by title and `nextCursor` is not null

#### Scenario: Following the cursor
- **GIVEN** 120 Albums, some sharing a title
- **WHEN** a client follows `nextCursor` until it is null
- **THEN** every Album is returned exactly once, in title then id order

#### Scenario: Bad paging parameters
- **WHEN** a client sends `GET /api/albums?limit=101`
- **THEN** the response status is 400 Bad Request

### Requirement: Albums page loads a page at a time
The Albums page SHALL load its list, and its search results, a page at a time with infinite scroll and a *Load more* button while more
pages exist. Changing the query starts again from the first page. A live update of Albums reloads the pages already loaded and keeps the
scroll position.

#### Scenario: Load more
- **GIVEN** more Albums than one page
- **WHEN** a visitor activates *Load more*
- **THEN** the next Albums are appended and the button disappears after the last page

#### Scenario: New query restarts
- **GIVEN** a visitor loaded 3 pages of results
- **WHEN** they change the query
- **THEN** the results start again from the first page

### Requirement: List the Tracks of a Tune
The system SHALL answer `GET /api/tunes/{id}/tracks`, to anonymous clients too, with the Tracks that contain the Tune in a resolved Performance, as a page `{ items, nextCursor }` ordered by Track title (ignoring case, then id). Each item SHALL carry the Track's `id` and `title`, its Artist (`artist`, `artistId`, absent when none), its Album (`album`, `albumId`, absent when none), `startOffsetSeconds` of the Tune in the Track and `catalogue` (true for a Catalogue Track). A Track that contains the Tune more than once SHALL appear once, with the offset of its first Performance. `limit` (default 50, at most 100) sets the page size and `after` takes the `nextCursor` of the previous page; a `limit` outside 1..100 or an `after` the system did not issue SHALL answer 400. A Tune with no such Track, or an unknown Tune, SHALL answer 200 OK with an empty page.

#### Scenario: Tracks across the catalogue
- **GIVEN** two Tracks contain the Tune "The Kesh" in resolved Performances and a third does not
- **WHEN** a client requests `GET /api/tunes/{id}/tracks`
- **THEN** `items` holds the two Tracks with their title, Artist, Album and start offset

#### Scenario: A Catalogue Track
- **GIVEN** a Catalogue Track whose Performances are all resolved and include "The Kesh"
- **WHEN** a client requests the Tracks of "The Kesh"
- **THEN** the Catalogue Track is in `items` with `catalogue` true

#### Scenario: Unresolved Performances do not count
- **GIVEN** a Track with a Performance listed as "The Kesh" that belongs to no Tune
- **WHEN** a client requests the Tracks of the Tune "The Kesh"
- **THEN** that Track is not in `items`

#### Scenario: Same Tune twice in a Track
- **GIVEN** a Track holding "The Kesh" at positions 1 and 3
- **WHEN** a client requests the Tracks of "The Kesh"
- **THEN** the Track appears once, with the start offset of position 1

#### Scenario: Paging
- **GIVEN** 120 Tracks contain the Tune
- **WHEN** a client follows `nextCursor` with `limit=50` until it is null
- **THEN** every Track is returned exactly once over 3 pages

#### Scenario: Invalid paging parameters
- **WHEN** a client sends `?limit=0`, `?limit=101` or `?after=garbage`
- **THEN** the response status is 400 Bad Request

#### Scenario: Tune never recorded
- **WHEN** a client requests the Tracks of a Tune no Track contains
- **THEN** the response status is 200 OK and `items` is empty with a null `nextCursor`

### Requirement: Duplicate audio is detected on upload
The system SHALL store a content hash (SHA-256 of the audio bytes) with each Track that has audio. `POST /api/tracks` and `POST /api/tracks/{id}/audio` SHALL refuse audio whose hash is that of an existing Track with 409 Conflict, naming the existing Track's id in the body, and store nothing, unless the optional part `allowDuplicate` is `true`, in which case the Track is stored as usual.

#### Scenario: Same audio uploaded twice
- **GIVEN** a Track exists whose audio is the file `reel.mp3`
- **WHEN** an authenticated client uploads the same bytes under another name
- **THEN** the response status is 409 Conflict and the body names the existing Track's id
- **AND** no track is stored

#### Scenario: Duplicate confirmed
- **GIVEN** a Track exists whose audio is the file `reel.mp3`
- **WHEN** an authenticated client uploads the same bytes with `allowDuplicate` set to `true`
- **THEN** the response status is 201 Created and a second Track is stored

#### Scenario: Different audio
- **WHEN** an authenticated client uploads a file whose bytes no Track has
- **THEN** the response status is 201 Created

### Requirement: A Track may be declared a Session recording
`POST /api/tracks` SHALL accept the optional part `sessionRecording` (`true` or `false`, default `false`). A Track created with `true` SHALL be a Session recording, shown as such in the Track's JSON (`sessionRecording`). A Session recording SHALL have no Album from an Album hint and none SHALL be looked for. The flag is never set by the system.

#### Scenario: Declared Session recording
- **WHEN** an authenticated client uploads a file with `sessionRecording` set to `true`
- **THEN** the stored track has `sessionRecording` true

#### Scenario: Not declared
- **WHEN** an authenticated client uploads a file without `sessionRecording`, and the track ends with no Album
- **THEN** the stored track has `sessionRecording` false

### Requirement: An Album hint fills only what the tags lack
`POST /api/tracks` SHALL accept the optional part `albumHint`, the title suggested by the folder the file came from. It SHALL be kept with the Track and, when the file's tags have been read, used as the Track's Album title only if no Account provided an Album and the tags give none, and the Track is not a Session recording. Tracks with the same Artist and hint (ignoring case and surrounding whitespace) SHALL share one Album. A Track given an `album` part or an Album by its tags SHALL ignore the hint.

#### Scenario: Tags lack an Album
- **GIVEN** two files uploaded with `albumHint` "Live at Doolin" and `artist` "The Boys", whose tags have no album
- **THEN** both Tracks are on the same Album titled "Live at Doolin"

#### Scenario: Tags win
- **GIVEN** a file uploaded with `albumHint` "Live at Doolin" whose tags give the album "Hills of Clare"
- **THEN** the Track's Album is "Hills of Clare"

#### Scenario: Declared Album wins
- **WHEN** a file is uploaded with `album` "Mine" and `albumHint` "Live at Doolin"
- **THEN** the Track's Album is "Mine"

#### Scenario: Session recording ignores the hint
- **WHEN** a file is uploaded with `sessionRecording` true and `albumHint` "Live at Doolin"
- **THEN** the Track has no Album

### Requirement: Import a directory from the UI
The upload page SHALL let the Account choose a directory. Every file of the directory (subfolders included) with a supported audio extension SHALL become a queue item; other files SHALL be ignored and counted in a note. Items SHALL upload one at a time, in the directory's order. Each item SHALL show its status: waiting, uploading with a progress bar, done, cancelled, failed or rejected with the reason, or skipped as a duplicate. A file over 100 MB or of an unsupported format SHALL be rejected before sending with the same message the single upload shows. The import SHALL offer an Artist and an Album for the whole batch, an Artist and an Album per folder group, and an Artist and an Album per file, each more specific value overriding the broader one and a field left empty inheriting it; the fields SHALL be editable until the file starts uploading. None of these fields SHALL be required: the import SHALL start with all of them empty, and a file with no value is sent without `artist` and `album`, leaving them to its tags and its folder hint. Each item sends the `artist` and `album` it resolves to, else the `albumHint` of its folder name, and `sessionRecording` according to the batch setting and its own override.

#### Scenario: Directory queued
- **GIVEN** alice is on the upload page
- **WHEN** alice chooses a directory with three mp3 files and a `cover.jpg`
- **THEN** three items are queued and wait for "Import", which starts the first while the others wait
- **AND** a note says that one file was ignored

#### Scenario: One at a time
- **GIVEN** a queue of three items
- **WHEN** the first finishes
- **THEN** the second starts, and never more than one request is in flight

#### Scenario: Rejected item
- **WHEN** a queued file is over 100 MB
- **THEN** its item shows it as rejected with the file too large message, nothing is sent for it, and the queue goes on

#### Scenario: Cancel and retry
- **GIVEN** an item is uploading
- **WHEN** alice cancels it
- **THEN** its request is aborted and it shows as cancelled with a "Retry" control, and the queue goes on
- **AND** activating "Retry" on a cancelled or failed item queues it again

#### Scenario: Duplicate warning
- **GIVEN** the server answers 409 for an item
- **THEN** the item shows as skipped, with a warning that a Track with the same audio exists and a link to it
- **AND** "Upload anyway" resends it with `allowDuplicate` true

#### Scenario: Session recording declared for the batch
- **GIVEN** alice ticks "These are Session recordings" for the batch and clears it for one item
- **THEN** every item but that one is sent with `sessionRecording` true

#### Scenario: Folder name hint
- **WHEN** alice imports the directory "Live at Doolin" with files in it and gives no Album
- **THEN** each file is sent with `albumHint` "Live at Doolin", and no `album`

#### Scenario: Artist and Album for the batch
- **WHEN** alice sets the batch Artist "Michael McGoldrick" and Album "Arc" and imports eleven files
- **THEN** each file is sent with `artist` "Michael McGoldrick" and `album` "Arc", and the eleven Tracks are on one Album

#### Scenario: Override one file
- **GIVEN** a batch Album "Arc"
- **WHEN** alice sets the Album of one waiting file to "Arc (live)"
- **THEN** that file is sent with `album` "Arc (live)" and the others with "Arc"

#### Scenario: Nothing filled in
- **WHEN** alice chooses a directory and starts the import without filling any Artist or Album
- **THEN** the import starts, and each file is sent with no `artist` and no `album`, only the `albumHint` of its folder

#### Scenario: Suggest from the folder
- **GIVEN** a directory named "Michael McGoldrick – Arc (2018)"
- **THEN** the import offers "Use it" to fill the batch Artist and Album, and fills nothing by itself

#### Scenario: Locked once uploading
- **GIVEN** an item is uploading
- **THEN** its Artist and Album fields are read-only

### Requirement: A Track's Artist and Album title are stored as best effort
The system SHALL store whatever a Track names (declared at upload or in an edit, read from the file's tags, or hinted by its import directory): the Artist when it has a name, and, unless the Track is a Session recording, the Album when it has a title, matched on Artist and title ignoring case and surrounding whitespace and created when absent. A Track with a title and no Artist SHALL be put on an Album with no Artist. The Album's cover and release date stay empty until set or found.

#### Scenario: Declared Artist and album at upload
- **WHEN** an Account uploads a Track with Artist "Dervish" and album "Live in Palma"
- **THEN** that Artist and an Album "Live in Palma" by Dervish exist, and `GET /api/albums/{id}` lists the Track

#### Scenario: Album read from the tags
- **GIVEN** an uploaded Track whose tags name Artist "Dervish" and album "Live in Palma"
- **WHEN** the tags are applied
- **THEN** the Track is on that Album, and a second Track with the same tags joins it, creating no second Album

#### Scenario: Album with no Artist
- **WHEN** a Track has an album title "Live in Palma" and no Artist
- **THEN** an Album "Live in Palma" with no Artist exists and holds the Track

#### Scenario: Artist given later
- **GIVEN** a Track on the Artist-less Album "Live in Palma"
- **WHEN** an Account sets its Artist to "Dervish"
- **THEN** the Track is on the Album "Live in Palma" by Dervish

#### Scenario: Artist without album
- **WHEN** a Track has Artist "Dervish" and no album title
- **THEN** the Artist exists and no Album is created

#### Scenario: Album title changed in an edit
- **WHEN** an Account changes a Track's album title to "Harmony Hill"
- **THEN** the Track leaves its former Album and is on the Album "Harmony Hill" by its Artist

#### Scenario: Session recording
- **WHEN** a Track declared a Session recording has an album title
- **THEN** no Album is created for it

### Requirement: Provenance of Album and Artist values
The system SHALL record, for an Album's cover and release date, an Artist's kind and each Band member, whether it was declared by an Account or found by a named source, and SHALL expose it in the Album and Artist representations.

#### Scenario: Found cover is marked
- **WHEN** an Album's cover was found by thesession.org
- **THEN** `GET /api/albums/{id}` states that the cover was found, with its source

#### Scenario: Edit makes a value declared
- **GIVEN** an Album with a found release date
- **WHEN** an Account edits the release date
- **THEN** its Provenance becomes declared

### Requirement: Found values only fill empty ones
Commands from enrichment SHALL fill an Album's cover or release date, an Artist's kind and a Band's members only when the value is empty or itself found by a lower-priority source; they SHALL NOT change a declared value.

#### Scenario: Declared kind kept
- **GIVEN** an Artist an Account classified as Musician
- **WHEN** enrichment finds it to be a Band
- **THEN** the Artist remains a Musician

### Requirement: An Album is unique by Artist and title
The system SHALL refuse to create an Album by hand when one already exists with the same Artist (or none) and the same title, ignoring case and surrounding whitespace, with 409 Conflict.

#### Scenario: Duplicate Album
- **GIVEN** an Album "Live in Palma" by Dervish
- **WHEN** an Account creates an Album " live in palma " by "dervish"
- **THEN** the response is 409 Conflict and no second Album exists

### Requirement: Declared Bands can be found by normalised name
The system SHALL let other modules look up the Bands that an Account declared (not found by a source) whose name equals a given name ignoring case, surrounding whitespace, punctuation and a leading "The", answering each with its members. It SHALL answer nothing for an Artist that is a Musician, unclassified or found by a source.

#### Scenario: Found ignoring a leading "The"
- **GIVEN** a Band "The Bothy Band" whose kind an Account declared
- **WHEN** the declared Bands named "Bothy Band" are looked up
- **THEN** "The Bothy Band" is answered with its members

#### Scenario: A found Band is not declared
- **GIVEN** a Band whose kind a source found
- **WHEN** declared Bands of that name are looked up
- **THEN** nothing is answered

### Requirement: Review queue of Tracks the import could not complete
The system SHALL accept the optional query parameter `review` on `GET /api/tracks`. With `review=true` the page SHALL hold only the Tracks to review, in the same order and with the same `limit`, `after` and `nextCursor` as the unfiltered list. A Track to review is a Track that is not a Session recording, is not a Catalogue Track, and has no Album or has no Set. The queue SHALL be derived at read time: it is never stored, so a Track leaves it as soon as it has an Album and a Set, or is declared a Session recording. With `review` absent or `false` the list SHALL be unchanged.

#### Scenario: A Track with no Album is to review
- **GIVEN** a Track with a Set and no Album, and a Track with a Set and an Album
- **WHEN** a client requests `GET /api/tracks?review=true`
- **THEN** the page holds only the first Track

#### Scenario: A Track with no Set is to review
- **GIVEN** a Track with an Album and no Set
- **WHEN** a client requests `GET /api/tracks?review=true`
- **THEN** the page holds that Track

#### Scenario: A Session recording is never to review
- **GIVEN** a Session recording with no Album and no Set
- **WHEN** a client requests `GET /api/tracks?review=true`
- **THEN** the page does not hold it

#### Scenario: A Catalogue Track is never to review
- **GIVEN** a Catalogue Track with no Set
- **WHEN** a client requests `GET /api/tracks?review=true`
- **THEN** the page does not hold it

#### Scenario: Completing a Track takes it out of the queue
- **GIVEN** a Track with no Album in the queue
- **WHEN** its owner edits it onto an Album
- **AND** it has a Set
- **THEN** `GET /api/tracks?review=true` no longer holds it

#### Scenario: Paging the queue
- **GIVEN** three Tracks to review and a `limit` of 2
- **WHEN** a client requests the first page, then the page after its `nextCursor`
- **THEN** the pages hold 2 then 1 Tracks, newest first, and the last `nextCursor` is null

#### Scenario: Without the parameter the list is unchanged
- **WHEN** a client requests `GET /api/tracks` or `GET /api/tracks?review=false`
- **THEN** every Track is listed as before

### Requirement: The Tracks page offers the review queue
The Tracks page SHALL offer a "To review" filter. Activating it SHALL list the Tracks to review, loaded from `GET /api/tracks?review=true`, and each entry SHALL say what is missing ("No album", "No set", or both). The filter SHALL be a toggle button with a pressed state, reachable by keyboard, and it SHALL show an empty-state message when the queue is empty. The queue SHALL be read again on live `track.indexed` and `track.unindexed` events. Deactivating the filter returns to the search results.

#### Scenario: Show the queue
- **GIVEN** the API answers one Track with no Album for `review=true`
- **WHEN** a visitor activates "To review" on the Tracks page
- **THEN** the page lists that Track with the hint "No album"

#### Scenario: Empty queue
- **GIVEN** the API answers an empty page for `review=true`
- **WHEN** a visitor activates "To review"
- **THEN** the page says no Track needs review

#### Scenario: Leave the queue
- **WHEN** the visitor deactivates "To review"
- **THEN** the page lists the search results again

### Requirement: Tracks carry their date added and duration
Every Track the API returns SHALL include `createdAt` (when it was stored) and `durationSeconds` (its audio length, absent for a Catalogue Track and until the waveform has been built). An Album SHALL include `durationSeconds`, the sum of its Tracks' durations, absent when none is known.

#### Scenario: Date added
- **WHEN** a client reads a Track
- **THEN** it has `createdAt`

#### Scenario: Duration of audio
- **GIVEN** a Track whose audio is 252 seconds long and whose waveform is built
- **THEN** its `durationSeconds` is 252

#### Scenario: No duration yet
- **GIVEN** a Catalogue Track, or a Track whose waveform is not built
- **THEN** it has no `durationSeconds`

#### Scenario: Album duration
- **GIVEN** an Album whose two Tracks last 252 and 120 seconds
- **THEN** its `durationSeconds` is 372

### Requirement: A Track names its Artist by id
Every Track the API returns, in a list, a search result or on its own, SHALL include `artistId` when it has an Artist, so a client can link the Artist's name to its page, and no `artistId` when it has none.

#### Scenario: A Track with an Artist
- **GIVEN** a Track by Altan
- **WHEN** a client reads it
- **THEN** it has `artist` "Altan" and the `artistId` of that Artist

#### Scenario: A Track without an Artist
- **GIVEN** a Track with no Artist
- **THEN** it has no `artistId`

### Requirement: Tracks are listed as rows
The UI track list SHALL show each Track as one row: play button, generated artwork, title above the Artist, Album, date added, duration, and the Favourite, Playlist and actions controls. The title SHALL be the most prominent text, with a second line of the Artist and, when the Track has Performances, its Dance types and first Tune names ("jig · reel · Cooley's, The Kesh +1"), truncated rather than wrapped. A row SHALL show no waveform. Colours SHALL come from the theme tokens.

#### Scenario: A row
- **GIVEN** a Track "Drowsy Maggie / The Rakes of Kildare" by "Dervish" on "Playing with Fire", 4:12 long
- **THEN** its row shows the play button, the title with "Dervish" under it, "Playing with Fire", its date added and "4:12"

#### Scenario: Tunes on the second line
- **GIVEN** a Track with the Performances "Cooley's" (reel), "The Kesh" (jig) and "Morrison's" (jig)
- **THEN** its row's second line shows the Artist, then "reel · jig" and "Cooley's, The Kesh +1"

#### Scenario: Missing details are left out
- **GIVEN** a Track with no Artist and no Album
- **THEN** its row shows no empty Artist line and a dash in the Album column

#### Scenario: No waveform in the list
- **WHEN** the Tracks page is shown
- **THEN** no row contains a waveform

#### Scenario: Playing row
- **GIVEN** a Track is loaded in the player
- **THEN** its row is highlighted and its play button is a pause button while it plays

### Requirement: List and Compact views
The Tracks page SHALL offer a List / Compact switch, remembered by the browser. List SHALL show the Dance types and first Tune names on the row's second line, and the rest of a Track's information (Owner, tags, every Tune with key and offset, comments) only in the row's expander. Compact SHALL show one line per Track with a *Tunes* column listing its Tunes' names in order, truncated rather than wrapped. Under 640px Compact SHALL behave as List.

#### Scenario: List keeps the details behind the expander
- **GIVEN** the List view and a Track with two Tunes
- **THEN** the row's second line names its Tunes, and its tags, Owner, keys and offsets show only when its expander is opened

#### Scenario: Compact shows the Tunes
- **GIVEN** the Compact view and a Track whose Performances are "Cooley's" then "The Kesh"
- **THEN** its single line shows "Cooley's · The Kesh" in the Tunes column

#### Scenario: Unresolved Performance
- **GIVEN** the Compact view and a Track whose second Performance is unresolved, listed as "Mystery Jig"
- **THEN** the Tunes column shows "Mystery Jig" in its place

#### Scenario: The choice is remembered
- **WHEN** a visitor chooses Compact and reloads the page
- **THEN** the page opens in Compact

#### Scenario: Phone
- **GIVEN** a viewport of 400px and the Compact view chosen
- **THEN** rows are shown as in List, with the Tunes on the second line

### Requirement: A row expands to its details
Activating a row's expander SHALL show, full width under the row: Owner, tags (each a filter), description, and the *Tunes* list as aligned columns of position, Tune name with Dance type, start offset, key and Identification state (key and state only when known). Notes SHALL be on a second line under the name. Sheet music and comments SHALL be behind their own toggles. Opening and closing SHALL NOT move the row's title.

#### Scenario: Open the details
- **GIVEN** a Track with Performances "Cooley's" (key Em, 0:00) and "The Kesh" (key G, 1:35.5)
- **WHEN** a visitor opens its expander
- **THEN** the *Tunes* list shows position, name, offset and key of each, with the offsets and keys aligned

#### Scenario: Narrow screen
- **GIVEN** a viewport of 400px and a Performance with a long name, key G and an Identification state
- **THEN** the name is on the first line and the offset, key and state together on the second, the state not split over two lines

#### Scenario: No layout jump
- **WHEN** a visitor opens then closes a row's expander
- **THEN** the left position of the row's title is the same before and after

### Requirement: A Performance's start offset plays from there
In a row's *Tunes* list the start offset SHALL be a button that plays the Track from that offset, starting it or moving it when already loaded. A Catalogue Track has no audio: its offsets SHALL be plain text.

#### Scenario: Play from the offset
- **GIVEN** a Track with audio whose second Performance starts at 1:35.5
- **WHEN** a visitor activates that offset
- **THEN** the Track plays from 1:35.5

#### Scenario: Track already loaded
- **GIVEN** the Track is loaded at 0:10
- **WHEN** a visitor activates the offset 1:35.5
- **THEN** playback moves to 1:35.5 and continues

#### Scenario: Catalogue Track
- **GIVEN** a Catalogue Track with Performances
- **THEN** each start offset is plain text, not a button

### Requirement: Select Tracks in a list
Every row of a Tracks list SHALL offer a checkbox, shown on hover and on focus (always on touch). Selecting a Track SHALL replace the toolbar with an action bar showing the number selected, "Add to album", "Add to playlist", "Set artist" and "Clear selection". Shift-click SHALL select the range from the last selected row. The selection SHALL be cleared by the control, by Escape, and when the list's query changes.

#### Scenario: Select
- **WHEN** a logged-in visitor ticks three rows
- **THEN** the toolbar is replaced by the action bar reading "3 selected"

#### Scenario: Range
- **GIVEN** row 1 is selected
- **WHEN** the visitor shift-clicks row 4
- **THEN** rows 1 to 4 are selected

#### Scenario: Clear
- **GIVEN** a selection
- **WHEN** the visitor presses Escape
- **THEN** nothing is selected and the toolbar returns

#### Scenario: Anonymous visitor
- **GIVEN** nobody is logged in
- **THEN** rows offer no checkbox

### Requirement: Add a selection to an Album
"Add to album" SHALL open a picker of Albums matching the typed words, with a "Create" entry for a new title whose Artist is the common Artist of the selection (asked when they differ). Choosing an Album SHALL append the selected Tracks to it and confirm how many were added. A selection that holds a Track the Account may not change SHALL be refused as a whole with a message naming it.

#### Scenario: Add to an existing Album
- **GIVEN** three selected Tracks and the Album "Arc"
- **WHEN** the visitor chooses "Arc"
- **THEN** the browser sends `POST /api/albums/{id}/tracks` with the three ids and a message says three Tracks were added

#### Scenario: Create from the selection
- **GIVEN** three selected Tracks all by "Michael McGoldrick"
- **WHEN** the visitor types "Arc (live)" and chooses "Create"
- **THEN** the Album "Arc (live)" by "Michael McGoldrick" is created and holds the three Tracks

#### Scenario: A Track that may not be moved
- **GIVEN** the selection holds a Track owned by bob and alice is not an administrator
- **WHEN** alice chooses an Album
- **THEN** no Track is added and the message names that Track

### Requirement: Edit a track in a drawer
Activating "Edit" SHALL open a drawer beside the list with the title (required), Artist and Album as fields, and the description behind an "Add a description" link. The Album field SHALL suggest existing Albums of the Artist and allow a new title. Each Performance SHALL show only its Tune and start offset; its key, notes and ABC SHALL be in a "Details" section that is closed unless one of them has a value. Saving SHALL return to the same row.

#### Scenario: Calm form
- **GIVEN** a Track with two Performances that have no key, notes or ABC
- **WHEN** alice opens "Edit"
- **THEN** the drawer shows the title, Artist, Album and, per Tune, only the start offset

#### Scenario: Details open when filled
- **GIVEN** a Performance with key D and an ABC
- **WHEN** alice opens "Edit"
- **THEN** that Performance's Details are open and the others closed

#### Scenario: Album suggestion
- **GIVEN** the Artist "Dervish" has the Album "Playing with Fire"
- **WHEN** alice types "Play" in the Album field
- **THEN** "Playing with Fire" is suggested

### Requirement: A Track has its own page
The UI SHALL provide a Track page at `/tracks/{id}` with the title, Artist (linking to its Artist page), Album (linking to its Album page), play, Favourite, Playlist, the large waveform with a marker for each Performance's start, the *Tunes* list with play-from-offset, Transcriptions behind a toggle, comments, and the player's queue as "Up next". Clicking the waveform SHALL seek the Track, or start it at that point when it is not loaded. An unknown id SHALL show "Track not found".

#### Scenario: Waveform and markers
- **GIVEN** a Track with Performances at 0:00 and 2:04 and a `READY` waveform
- **WHEN** a visitor opens its page
- **THEN** the waveform is shown with two markers at those offsets

#### Scenario: Seek on the page
- **GIVEN** the Track is loaded and 200 seconds long
- **WHEN** the visitor clicks its waveform at three quarters
- **THEN** playback continues from about 150 seconds

#### Scenario: Not found
- **WHEN** a visitor opens `/tracks/unknown`
- **THEN** the page says "Track not found"

#### Scenario: Pending waveform
- **GIVEN** the waveform is `PENDING`
- **THEN** the page shows a flat placeholder and shows the waveform once the live event announces it

### Requirement: Edit an Album
An authenticated Account SHALL change an Album's title, Artist, release date and description (all but the title and Artist optional) with `PUT /api/albums/{id}` and respond 200 with the Album, 404 when it does not exist and 400 for a blank title or Artist. Changing the title or Artist to those of another Album SHALL be refused with 409 (an Album is unique by Artist and title). `album.changed` SHALL be published.

#### Scenario: Edit the title
- **GIVEN** the Album "Arc"
- **WHEN** alice sends `PUT /api/albums/{id}` with the title "Arc (2018)"
- **THEN** the response is 200 and `GET /api/albums/{id}` returns the new title

#### Scenario: Description
- **WHEN** alice sets the description "Recorded live in Dublin"
- **THEN** `GET /api/albums/{id}` returns it, and omitting it later clears it

#### Scenario: Name taken
- **GIVEN** Michael McGoldrick has the Albums "Arc" and "Wired"
- **WHEN** alice renames "Wired" to "Arc"
- **THEN** the response is 409 and nothing changes

#### Scenario: Unauthenticated
- **WHEN** a client without credentials sends the request
- **THEN** the response is 401

### Requirement: Add Tracks to an Album
An authenticated Account SHALL append existing Tracks to an Album with `POST /api/albums/{id}/tracks` (body `{ "trackIds": [...] }`), responding 204. A Track already on another Album SHALL move to this one. Each Track SHALL be one the Account may change (its Owner, or an administrator), otherwise the whole request is refused with 403. An unknown Album or Track gives 404. Appended Tracks take the next positions in the given order.

#### Scenario: Append
- **GIVEN** an Album with two Tracks
- **WHEN** alice sends three of her Track ids
- **THEN** the response is 204 and the Album lists five Tracks, the new ones last in the given order

#### Scenario: Move from another Album
- **GIVEN** alice's Track is on "Wired"
- **WHEN** she adds it to "Arc"
- **THEN** it is on "Arc" only, and "Wired" closes the gap in its positions

#### Scenario: A Track of someone else
- **GIVEN** a Track owned by bob
- **WHEN** alice, who is not an administrator, adds it to an Album
- **THEN** the response is 403 and no Track of the request moved

### Requirement: Arrange the Tracks of an Album
An authenticated Account SHALL set an Album's Tracks with `PUT /api/albums/{id}/tracks` (body: the Track ids in the new order). Omitted Tracks that have audio SHALL leave the Album; omitted Catalogue Tracks SHALL be deleted. Reordering alone SHALL be open to any authenticated Account; adding or removing a Track needs the right to change it. A request that names a Track twice or a Track that exists nowhere SHALL be 400.

#### Scenario: Reorder
- **GIVEN** an Album with the Tracks A, B, C
- **WHEN** alice sends C, A, B
- **THEN** the response is 204 and `GET /api/albums/{id}` lists C, A, B with positions 1, 2, 3

#### Scenario: Remove a Track with audio
- **WHEN** alice sends the list without her Track B
- **THEN** B stays in the collection with no Album

#### Scenario: Remove a Catalogue Track
- **WHEN** a Catalogue Track is omitted
- **THEN** it is deleted

#### Scenario: Duplicate id
- **WHEN** the body names a Track twice
- **THEN** the response is 400 and the Album is unchanged

### Requirement: An Album has a cover
An authenticated Account SHALL set an Album's cover with `PUT /api/albums/{id}/cover` (an image sent as the body, JPEG, PNG or WebP, at most 2 MB) and remove it with `DELETE /api/albums/{id}/cover`. The type SHALL be checked from the bytes, not from the declared content type. The cover becomes declared; removing it leaves the generated gradient. Refusals: 400 not an image or of another type, 413 too large, 404 unknown Album, 401.

#### Scenario: Upload a cover
- **WHEN** alice sends a JPEG of 300 KB to `PUT /api/albums/{id}/cover`
- **THEN** the response is 204, `GET /api/albums/{id}` has a `coverUrl` and `coverSource` `declared`, and `GET /api/albums/{id}/cover` serves it

#### Scenario: Not an image
- **WHEN** alice sends a text file declared as `image/jpeg`
- **THEN** the response is 400 and the cover is unchanged

#### Scenario: Too large
- **WHEN** alice sends an image of 3 MB
- **THEN** the response is 413

#### Scenario: Remove
- **GIVEN** an Album with a found cover
- **WHEN** alice sends `DELETE /api/albums/{id}/cover`
- **THEN** the Album has no cover and no source

### Requirement: Search the net for an Album
The Album page and the Album edit dialog SHALL offer "Search the net" to an authenticated Account when the Album has an Artist and a title. It SHALL call `POST /api/albums/{id}/enrich`, show it is busy, then say what was found (or that nothing was, or that some sources could not be reached) and show the new Catalogue Tracks. The "Add an album" page SHALL offer the same as a choice, on by default, once the Album is created.

#### Scenario: Search from the Album page
- **GIVEN** alice is on the page of "At the End of the Day" by "Dervish", which has no Tracks
- **WHEN** she activates "Search the net" and the server finds eight tracks, six with Tunes
- **THEN** the page says it found eight tracks, six with tunes, and lists them as "No audio yet"

#### Scenario: Not enough to search
- **GIVEN** an Album with no Artist
- **THEN** "Search the net" is disabled with the reason

#### Scenario: Nothing found
- **WHEN** the server answers that nothing was found
- **THEN** the page says so and the Album is unchanged

#### Scenario: A source unreachable
- **WHEN** the answer lists an unreachable source
- **THEN** the page says that source could not be reached, besides what was found

#### Scenario: Anonymous visitor
- **GIVEN** nobody is logged in
- **THEN** the page offers no "Search the net"

#### Scenario: While adding an album
- **GIVEN** alice leaves the choice on when she creates "Wired" by "Michael McGoldrick"
- **THEN** after the Album is created the page shows its found tracks

### Requirement: A found bio is credited
The Artist page SHALL show the bio with its origin: a bio from Wikipedia SHALL carry "From Wikipedia" linking to the article and naming its licence (CC BY-SA), a generated bio SHALL be marked "Generated from the details", and a declared bio SHALL carry no mark. Editing the bio in the dialog SHALL make it declared and remove the mark.

#### Scenario: Wikipedia extract
- **GIVEN** an Artist whose bio came from Wikipedia
- **THEN** the page shows it with "From Wikipedia (CC BY-SA)" linking to the article

#### Scenario: Generated
- **GIVEN** a generated bio
- **THEN** the page marks it "Generated from the details" on a line below the bio, in text of at least 12 px

#### Scenario: Edited
- **WHEN** alice rewrites a generated bio and saves
- **THEN** the page shows it with no mark, and a later enrichment leaves it

### Requirement: Search the net for an Artist
The Artist page and the Artist edit dialog SHALL offer "Search the net" to an authenticated Account. Activating it SHALL call `POST /api/artists/{id}/enrich`, show that it is busy, then say which details were filled and which source found each, leaving the others empty and editable. Details that were found SHALL be marked with their source in the dialog and on the page.

#### Scenario: Fill the gaps
- **GIVEN** an Artist with no origin and no instruments
- **WHEN** alice activates "Search the net" and the answer fills the origin
- **THEN** the page shows the origin marked as found by its source, and the instruments still empty with "+ Add…"

#### Scenario: Nothing found
- **WHEN** the answer fills nothing
- **THEN** the page says nothing was found

#### Scenario: Declared details are kept
- **GIVEN** an Artist whose origin alice wrote
- **THEN** it is not marked as found after the search

### Requirement: Imported audio takes the place of a Catalogue Track
An upload sent with `matchCatalogue` true, whose Artist and Album are known, SHALL take the place of the one Catalogue Track of that Album without audio whose title equals the upload's title, ignoring case, punctuation, surrounding whitespace and a leading track number. The audio SHALL be attached to that Catalogue Track and no separate Track created; the response SHALL be 201 with that Track. With no match, or several, the upload SHALL be a Track of its own as usual.

#### Scenario: Takes the place
- **GIVEN** the Album "Arc" by "Michael McGoldrick" has the Catalogue Track "Five and Drive"
- **WHEN** an upload titled "01 Five and Drive" by that Artist on that Album is sent with `matchCatalogue` true
- **THEN** the Catalogue Track now has the audio and the Album still has one Track of that title

#### Scenario: Two candidates
- **GIVEN** two Catalogue Tracks of the Album match the title
- **THEN** the upload is a separate Track

#### Scenario: Not asked for
- **WHEN** the same upload is sent without `matchCatalogue`
- **THEN** it is a separate Track and the suggestion of Catalogue Tracks applies as before

### Requirement: A directory import takes the place of Catalogue Tracks
Each file of a directory import SHALL be sent with `matchCatalogue` true, so that audio lands on the Catalogue Tracks that an earlier search found, and the item SHALL say so ("Added to the Album's track 3") when it did.

#### Scenario: Files land on found tracks
- **GIVEN** the Album "Arc" has eleven Catalogue Tracks found by a search
- **WHEN** alice imports its eleven files
- **THEN** the Album ends with eleven Tracks that have audio and no "No audio yet" row

#### Scenario: Message
- **WHEN** a file takes the place of a Catalogue Track
- **THEN** its queue item says so

### Requirement: Search the net for a Track
A Track's expander SHALL offer "Search the net" to an authenticated Account, calling `POST /api/tracks/{id}/enrich` and showing what was found when the page refreshes through the live update.

#### Scenario: Track
- **GIVEN** alice opens the expander of a Track with no Album
- **WHEN** she activates "Search the net"
- **THEN** the Track shows its Album once found, through the live update

### Requirement: The Track page leads to its Set
The Track page SHALL show, beside play, an "Open set" link to the Set the Track records when it has one, with the Set's name in the header; when it has none because a Performance is unresolved it SHALL show that action disabled with the reason "Resolve every tune to get a set". Each Tune of the *Tunes* list SHALL link to its Tune page and to "Sets with this tune" (`/sets?tuneId=`, the Sets page filtered on that Tune). No Set SHALL be created or changed from the page.

#### Scenario: Track with a Set
- **GIVEN** a Track whose Performances are all resolved
- **THEN** its page shows "Open set", and activating it goes to that Set's page

#### Scenario: Unresolved Performance
- **GIVEN** a Track whose second Performance is unresolved
- **THEN** "Open set" is disabled with "Resolve every tune to get a set"

#### Scenario: Sets with this tune
- **WHEN** the visitor activates "Sets with this tune" on "The Kesh"
- **THEN** the browser goes to the Sets page filtered on that Tune

### Requirement: Count the Tracks of several Tunes or Sets
The track module SHALL serve `GET /api/tunes/track-counts` and `GET /api/sets/track-counts`, public, taking repeated `id` parameters and answering a JSON object mapping each id to its number of Tracks (distinct Tracks with a resolved Performance of the Tune, Catalogue Tracks included; Tracks recording the Set), 0 when none or unknown, in one grouped query. More than 100 distinct ids SHALL be refused with 400.

#### Scenario: Counts of several Tunes
- **GIVEN** "The Kesh" in a Track that holds it twice and in a Catalogue Track, plus an unresolved Performance, and a Tune never recorded
- **WHEN** a visitor requests `/api/tunes/track-counts?id=<kesh>&id=<unused>&id=unknown`
- **THEN** the answer is `{"<kesh>": 2, "<unused>": 0, "unknown": 0}`

#### Scenario: Counts of several Sets
- **GIVEN** a Set recorded by one Track
- **WHEN** a visitor requests `/api/sets/track-counts?id=<set>&id=unknown`
- **THEN** the answer maps the Set to 1 and "unknown" to 0

#### Scenario: Too many ids
- **WHEN** a visitor requests the counts of 101 distinct ids
- **THEN** the answer is 400

### Requirement: Controls can be used by everyone
Every control of the new screens SHALL be keyboard operable with a visible focus ring. Icon-only controls SHALL be named by action and target ("More actions for Cooley's"), and a play-from-offset control by Tune and time ("Play The Kesh from 2:04"). Targets SHALL be at least 44 px (36 px in a Compact row). Headings SHALL not skip a level, filled controls with text SHALL use `accent-strong` (`accent` is for icons and large text), and text SHALL be at least 12 px.

#### Scenario: Named icon button
- **GIVEN** the row of the Track "Drowsy Maggie"
- **THEN** its heart, plus and menu controls are named "Add Drowsy Maggie to favourites", "Add Drowsy Maggie to a playlist" and "More actions for Drowsy Maggie"

#### Scenario: Play from an offset
- **WHEN** a screen reader reaches the offset control of the second Tune of a Track
- **THEN** it reads "Play The Rakes of Kildare from 2:04"

#### Scenario: Heading levels
- **WHEN** the Track page, the Artist page or the Import page is shown
- **THEN** its sections are h2 under the page's h1, with no skipped level

#### Scenario: Accent fills
- **WHEN** a filled button or avatar carries text
- **THEN** its background is `accent-strong`, which `palette.test.ts` checks against white

### Requirement: Empty and failed states are shown
The Tracks, Albums, Artists and Sets pages SHALL show a message and the next step when the collection is empty ("No tracks yet. Upload or import audio") and "No results for <query>" with "Clear filters" when a search finds nothing; an Artist with no Albums SHALL show "No albums yet" with "Search the net" for an Account. A failed upload or Identification SHALL keep its row with the reason and a "Retry" action, and a waveform that is loading SHALL show the placeholder of "Seek within the track".

#### Scenario: Empty collection
- **GIVEN** no Tracks exist
- **THEN** the Tracks page shows "No tracks yet" with Upload and Import actions

#### Scenario: No results
- **WHEN** a search finds no Track
- **THEN** the page shows "No results for \"xyz\"" and a "Clear filters" action

#### Scenario: Artist without Albums
- **GIVEN** an Artist with no Album
- **THEN** its page shows "No albums yet"

#### Scenario: Failed upload
- **GIVEN** an upload of a file the server refuses
- **THEN** the import queue keeps its row with the refusal and a "Retry" action

#### Scenario: Failed identification
- **GIVEN** the identification service is unreachable for a Track (it has `identificationFailed` true)
- **THEN** its row says "Identification failed" with "Retry", and the Track stays playable
- **AND** "Retry" asks for a re-run (`POST /api/tracks/{id}/identification`), after which the message is gone until the run fails again

### Requirement: Delete an Album
An authenticated Account SHALL delete an Album with `DELETE /api/albums/{id}`, responding 204. Tracks with audio SHALL stay, with no Album; Catalogue Tracks SHALL be deleted. An unknown Album is 404.

#### Scenario: Delete
- **GIVEN** an Album with one Track with audio and one Catalogue Track
- **WHEN** alice deletes it
- **THEN** the response is 204, the Track with audio remains with no Album and the Catalogue Track is gone

#### Scenario: Confirmation
- **WHEN** alice chooses "Delete album" in the editor
- **THEN** a confirmation says "Delete Arc? Its 7 tracks stay in Tracks" (or how many Catalogue Tracks go) and nothing is sent until she confirms

### Requirement: Albums are shown as a cover grid
The Albums page SHALL show Albums as a grid of covers (the generated gradient when there is none) with title, year and Artist, a filter by title or Artist, and the chips All, Complete and Missing audio. A card SHALL carry a badge when some of its Tracks lack audio ("3 of 8 with audio") or none has it ("No audio yet"), and a play button on hover. It SHALL load a page at a time and follow `album.changed`.

#### Scenario: Missing audio filter
- **GIVEN** the Album "Frankie Goes to Town" has only Catalogue Tracks
- **WHEN** the visitor chooses "Missing audio"
- **THEN** it is listed with its "No audio yet" badge, and an Album whose Tracks all have audio is not

#### Scenario: Play an Album
- **WHEN** the visitor activates a card's play button
- **THEN** the Album's playable Tracks are queued in order and the first plays

### Requirement: The Album page
The Album page SHALL show the cover, title, Artist (linking to its page), year, number of Tracks, duration and how many lack audio, then the Tracks in order as rows with their Tunes. A Catalogue Track SHALL be a dashed row marked "No audio yet" with an "Attach audio" control for an authenticated Account. When the Album has a description it SHALL be shown under the header. "Edit album" and "Add tracks" SHALL open the Album edit dialog for an authenticated Account.

#### Scenario: Placeholder row
- **GIVEN** an Album whose fifth Track is a Catalogue Track
- **THEN** its row is dashed, reads "No audio yet" and offers "Attach audio" to alice

#### Scenario: Anonymous visitor
- **GIVEN** nobody is logged in
- **THEN** the page offers no "Edit album", "Add tracks" or "Attach audio"

### Requirement: Edit an Album in a dialog
"Edit album" SHALL open a dialog with *Name & details* (title, Artist, release date, description, and a "Change cover" control with "Remove cover") and a *Tracks* tab. The Tracks tab SHALL list the Album's Tracks with a drag handle (and move up / down buttons for keyboard use) and a remove control, offer the current selection and a search of all Tracks to add, and apply everything on Save. Cancel SHALL change nothing. "Delete album" SHALL ask for confirmation.

#### Scenario: Reorder and save
- **GIVEN** the dialog open on an Album with three Tracks
- **WHEN** alice moves the third up and saves
- **THEN** the browser sends the new order with `PUT /api/albums/{id}/tracks` and the page lists it

#### Scenario: Keyboard
- **WHEN** alice focuses a Track's "Move up" button and activates it
- **THEN** the Track moves up and the move is announced

#### Scenario: Add from the selection
- **GIVEN** three Tracks selected on the Tracks page
- **WHEN** alice opens "Add tracks"
- **THEN** the three are offered with an "Add" control each

#### Scenario: Change the cover
- **WHEN** alice chooses an image with "Change cover" and saves
- **THEN** the image is sent with `PUT /api/albums/{id}/cover` and the page shows it

#### Scenario: Cancel
- **WHEN** alice removes a Track and cancels
- **THEN** no request is sent

### Requirement: An Artist has details
An Artist SHALL carry optional `origin` (text), `activeSince` (year), `instruments` (names, unique ignoring case), `bio` (text) and `website` (an http or https URL). Any authenticated Account SHALL set them with `PUT /api/artists/{id}/profile`: 200 with the Artist, 404 when unknown, 400 for an invalid year or URL; an absent field clears it. `artist.changed` SHALL be published.

#### Scenario: Complete the details
- **GIVEN** an Artist "Michael McGoldrick" with no details
- **WHEN** alice sets origin "Manchester", activeSince 1990 and instruments "flute" and "uilleann pipes"
- **THEN** `GET /api/artists/{id}` returns them

#### Scenario: Invalid website
- **WHEN** alice sets the website "javascript:alert(1)"
- **THEN** the response is 400

#### Scenario: Clear a field
- **GIVEN** an Artist with a bio
- **WHEN** the request omits the bio
- **THEN** the Artist has no bio

### Requirement: The Artist shows its details and counts
`GET /api/artists/{id}` SHALL return the details with the counts `trackCount`, `albumCount` and `tuneCount`.

#### Scenario: Counts
- **GIVEN** an Artist with two Tracks on one Album and three distinct Tunes
- **THEN** `GET /api/artists/{id}` returns `trackCount` 2, `albumCount` 1 and `tuneCount` 3

### Requirement: An Artist has a photo
An authenticated Account SHALL set an Artist's photo with `PUT /api/artists/{id}/photo` and remove it with `DELETE /api/artists/{id}/photo`, under the same rules as an Album cover (JPEG, PNG or WebP checked from the bytes, at most 2 MB). `GET /api/artists/{id}` SHALL return `photoUrl` and its source, and `GET /api/artists/{id}/photo` SHALL serve it without authentication.

#### Scenario: Upload a photo
- **WHEN** alice sends a PNG to `PUT /api/artists/{id}/photo`
- **THEN** the response is 204 and `GET /api/artists/{id}/photo` serves it

#### Scenario: No photo
- **GIVEN** an Artist with no photo
- **THEN** `GET /api/artists/{id}/photo` responds 404 and `photoUrl` is absent

### Requirement: Details record where they come from
Every Artist detail (origin, active since, instruments, bio, website, photo), a Band member's years and an Album's description SHALL record whether it was declared by an Account or found by a named source, and the representations SHALL expose it (`detailSources`: field to source). A value an Account sets or changes SHALL become declared; a value found by a source SHALL fill only an empty value or one found by a lower-priority source, never a declared one.

#### Scenario: Edit makes it declared
- **GIVEN** an Artist whose origin was found by a source
- **WHEN** alice changes the origin
- **THEN** `detailSources` says `origin` is `declared`

#### Scenario: Found value does not replace a declared one
- **GIVEN** an Artist whose bio alice wrote
- **WHEN** a source finds a bio for it
- **THEN** alice's bio remains

#### Scenario: Found value fills an empty one
- **GIVEN** an Artist with no origin
- **WHEN** a source finds one
- **THEN** the Artist has it, marked with that source

### Requirement: A Band's members have years
`PUT /api/artists/{id}/members` SHALL also accept each member as an object `{ "name": "...", "from": 2003, "until": 2008 }` with `from` and `until` optional years (`until` not before `from`, else 400), next to the plain names it accepts already. `GET /api/artists/{id}` SHALL return each member with its years, and a Musician's `bands` likewise.

#### Scenario: Members with years
- **WHEN** alice sets the members of "Lúnasa" to Michael McGoldrick from 2003 until 2008
- **THEN** `GET /api/artists/{id}` of the Band lists him with `from` 2003 and `until` 2008, and his own `bands` list "Lúnasa" with the same years

#### Scenario: Years before
- **WHEN** a member has `from` 2008 and `until` 2003
- **THEN** the response is 400 and the members are unchanged

#### Scenario: Plain names still work
- **WHEN** alice sends the members as names only
- **THEN** they become members with no years

### Requirement: Set the Artist of several Tracks
An authenticated Account SHALL set the Artist of several Tracks at once with `PATCH /api/tracks` (body `{ "trackIds": [...], "artist": "<name>" }`), responding 204. The name resolves like any Artist name (matched ignoring case and whitespace, created on first use); a blank name is 400. Each Track SHALL be one the Account may change, otherwise the whole request is 403 and no Track changes; an unknown Track is 404.

#### Scenario: Set the Artist
- **GIVEN** three of alice's Tracks with no Artist
- **WHEN** she sends their ids with the artist "Dervish"
- **THEN** the response is 204 and the three Tracks have the Artist "Dervish"

#### Scenario: A Track of someone else
- **GIVEN** one of the Tracks is bob's and alice is not an administrator
- **THEN** the response is 403 and none of the Tracks changed

### Requirement: Set the Artist of a selection
"Set artist" on the action bar SHALL ask for an Artist name (suggesting existing Artists), send it with `PATCH /api/tracks` and confirm how many Tracks changed; a 403 SHALL be shown as for "Add to album".

#### Scenario: Edit the Artist of a selection
- **GIVEN** three selected Tracks
- **WHEN** the visitor chooses "Set artist", types "Dervish" and confirms
- **THEN** the three rows show "Dervish" and a message says three Tracks changed

### Requirement: List Artists
`GET /api/artists` SHALL list Artists, without authentication, as pages with a cursor, each with its id, name, kind, instruments, origin, counts and `completeness` (the share of kind, instruments, origin, activeSince and bio that are set). It SHALL accept `q` (name, ignoring case), `kind` (`musician`, `band` or `none`), `instrument`, `needsInfo` (true for Artists with completeness under one half) and `sort` (`tracks`, `albums`, `tunes` or `name`, default `tracks`).

#### Scenario: Filter by kind
- **GIVEN** a Band, a Musician and an unclassified Artist
- **WHEN** a client lists with `kind=none`
- **THEN** only the unclassified Artist is returned

#### Scenario: Needs info
- **GIVEN** an Artist with only a kind and another with every field
- **WHEN** a client lists with `needsInfo=true`
- **THEN** only the first is returned

#### Scenario: Sort by tracks
- **GIVEN** Artists with 3 and 5 Tracks
- **WHEN** a client lists with the default sort
- **THEN** the one with 5 Tracks comes first

#### Scenario: Paging
- **GIVEN** more Artists than a page
- **THEN** the response carries a `nextCursor` and following it returns the next Artists without repeating any

### Requirement: The Artist's Albums and Tracks
`GET /api/artists/{id}/albums` SHALL list the Albums of an Artist, newest first, and `GET /api/artists/{id}/tracks` SHALL list its Tracks as pages, most recent first, each with its Performances. `GET /api/artists/{id}` SHALL also return `topTunes`, the Tunes it plays in most Tracks, at most ten, with their counts. All three need no authentication; an unknown Artist is 404.

#### Scenario: Albums of an Artist
- **GIVEN** Michael McGoldrick has the Albums "Arc" (2018) and "Wired" (2005)
- **WHEN** a client asks for his Albums
- **THEN** "Arc" comes before "Wired"

#### Scenario: Top Tunes
- **GIVEN** "The Kesh" is in four of an Artist's Tracks and "Cooley's" in two
- **THEN** `topTunes` lists "The Kesh" with 4 first, then "Cooley's" with 2

### Requirement: Browse Artists in the UI
The UI SHALL provide an Artists page at `/artists` (also in the main navigation) with the filter chips All, Bands, Musicians, Unclassified and Needs info, a name and instrument filter, a sort, and rows with the photo or an initials avatar, name, instruments and origin, kind, counts and a profile bar; an Artist with little known SHALL show "Complete details →". It SHALL load a page at a time and follow `artist.changed`.

#### Scenario: Needs info queue
- **WHEN** a visitor chooses "Needs info"
- **THEN** only Artists with little known are listed, each with "Complete details →"

#### Scenario: Open an Artist
- **WHEN** a visitor follows an Artist's name
- **THEN** the browser goes to its page

### Requirement: The Artist page
The Artist page at `/artists/{id}` SHALL show the photo (initials when there is none), the name, kind, counts, play and shuffle (playing the Artist's Tracks), the Albums as covers, the Tracks, most recent first, as rows with their Tunes, the Tunes it plays most, an *About* card with the details (each empty one as "+ Add…" for an authenticated Account), and "Member of" for a Musician or "Members" for a Band. An Artist name anywhere in the UI SHALL link to this page.

#### Scenario: Empty detail
- **GIVEN** an Artist with no bio and alice logged in
- **THEN** *About* shows "+ Add a short bio"

#### Scenario: Anonymous visitor
- **GIVEN** nobody is logged in
- **THEN** the page offers no "Edit details" and no "+ Add…"

#### Scenario: Band
- **GIVEN** a Band with two members
- **THEN** the page shows "Members" listing them, each linking to its page

### Requirement: Edit an Artist's details in a dialog
"Edit details" SHALL open a dialog with photo (change and remove), name, kind (unclassified, Musician, Band), origin, active since, instruments (added and removed one at a time), bio, website and the bands or members (each with optional years). Saving SHALL send the changed name (`/name`), the kind, the details, and a Musician's bands (`PUT /api/artists/{id}/bands`) or a Band's members (`/members`). A refusal (409 or 400) SHALL be shown at its field with the dialog kept open.

#### Scenario: Save
- **GIVEN** alice opens the dialog on an Artist
- **WHEN** she adds the instrument "flute" and saves
- **THEN** `PUT /api/artists/{id}/profile` is sent and the page shows "flute"

#### Scenario: Search from the dialog
- **WHEN** alice activates "Search the net" in the dialog
- **THEN** the fields that were empty are filled and marked with their source, and the fields she changed are not overwritten

#### Scenario: Photo and years
- **WHEN** alice chooses a photo, sets a Band member's years 2003 and 2008, and saves
- **THEN** the photo is sent with `PUT /api/artists/{id}/photo`, the years with the members call, and the page shows both

#### Scenario: A Musician's bands
- **GIVEN** alice opens the dialog on the Musician "Michael McGoldrick"
- **WHEN** she adds the band "Lúnasa" with the years 2003 and 2008, removes "Flook", and saves
- **THEN** `PUT /api/artists/{id}/bands` is sent with `{"bands": [{"name": "Lúnasa", "from": 2003, "until": 2008}]}` and the page shows "Member of" "Lúnasa"
- **AND** a 409 or 400 answer is shown at the bands field with the dialog kept open

#### Scenario: Kind refused
- **GIVEN** a Band with members
- **WHEN** alice chooses "Musician" and saves
- **THEN** the dialog stays open with the 409 message at the kind field

### Requirement: Rename an Artist
Any Account SHALL be able to rename an Artist with `PUT /api/artists/{id}/name` and a body `{name}`. The name SHALL be trimmed, not blank and at most 200 characters (400 otherwise), and SHALL NOT be another Artist's name ignoring case and surrounding whitespace (409 otherwise); an Artist MAY keep its own name or change only its case or spacing. The rename SHALL be announced as `ArtistChanged` with origin `ACCOUNT`. Its Tracks, Albums and search results SHALL show the new name.

#### Scenario: Rename and announce
- **GIVEN** alice is logged in and the Artist "Lunasa" has the Track "Morning Dew" on the Album "Sirius"
- **WHEN** she sends `PUT /api/artists/{id}/name` with ` Lúnasa `
- **THEN** the answer is 200 with the name "Lúnasa"
- **AND** `ArtistChanged` is published with origin `ACCOUNT` and the name "Lúnasa"

#### Scenario: The new name shows everywhere
- **GIVEN** the Artist "Lunasa" was renamed "Lúnasa"
- **THEN** `GET /api/tracks/{id}` of "Morning Dew" and `GET /api/albums` show the Artist "Lúnasa"
- **AND** shortly after, searching Tracks for "morning" and Albums for "sirius" shows the Artist "Lúnasa"

#### Scenario: Name already taken
- **GIVEN** the Artists "Lunasa" and "Altan"
- **WHEN** alice renames "Lunasa" to ` altan `
- **THEN** the answer is 409 and the Artist is still named "Lunasa"

#### Scenario: Its own name in another case
- **WHEN** alice renames "Lunasa" to "LUNASA"
- **THEN** the answer is 200 and the Artist is named "LUNASA"

#### Scenario: Blank or too long
- **WHEN** alice renames an Artist to a blank name, no name, or a name of 201 characters
- **THEN** the answer is 400 and the name is unchanged

#### Scenario: Unknown Artist or no Account
- **WHEN** a rename names no Artist, or is sent without an Account
- **THEN** the answer is 404, or 401

#### Scenario: Kind-only request unchanged
- **GIVEN** the Band "Lunasa"
- **WHEN** alice sends `PUT /api/artists/{id}` with `{"kind": null}`
- **THEN** the Artist is unclassified and keeps its name
- **AND** a rename leaves the kind as it is

### Requirement: Set a Musician's Bands
Any Account SHALL be able to replace the Bands an Artist belongs to with `PUT /api/artists/{id}/bands` and `{bands: [{name, from, until}]}`, mirroring `/members`: an empty list leaves none, a Band left keeps its other members, names are matched, created and validated like members and become Bands, and an unclassified Artist becomes a Musician. Memberships SHALL be declared. The Artist and each Band whose members changed SHALL be announced once as `ArtistChanged` with origin `ACCOUNT`.

#### Scenario: Set bands with years
- **GIVEN** alice is logged in, the Musician "Michael McGoldrick" is a member of "Flook", and the Band "Lúnasa" has the member "Kevin Crawford"
- **WHEN** she sends `PUT /api/artists/{id}/bands` with `[{"name": " lúnasa ", "from": 2003, "until": 2008}, {"name": "Capercaillie"}]`
- **THEN** the answer is 200 and `GET /api/artists/{id}` lists the bands "Capercaillie" and "Lúnasa" 2003 to 2008
- **AND** `GET` of "Lúnasa" lists the members "Kevin Crawford" and "Michael McGoldrick" 2003 to 2008, and "Flook" no longer lists him

#### Scenario: A new band is created
- **GIVEN** no Artist is named "Capercaillie"
- **WHEN** alice names "Capercaillie" among a Musician's bands
- **THEN** the Artist "Capercaillie" exists as a Band whose kind is declared, with the Musician as member

#### Scenario: The Musician and its Bands are announced
- **WHEN** alice sets the bands of "Michael McGoldrick" from "Flook" and "Lúnasa" 2003 to 2008 to "Lúnasa" 2003 to 2008 and "Capercaillie"
- **THEN** `ArtistChanged` with origin `ACCOUNT` is published once for "Michael McGoldrick", "Flook" and "Capercaillie"
- **AND** not for "Lúnasa", whose members did not change

#### Scenario: An empty list leaves no band
- **WHEN** alice sends an empty list for a Musician in "Lúnasa"
- **THEN** the Musician has no band and "Lúnasa" keeps its other members

#### Scenario: A Band has no bands
- **GIVEN** the Band "Lúnasa"
- **WHEN** alice sends `PUT /api/artists/{id}/bands` for it
- **THEN** the answer is 409

#### Scenario: A Musician is not a band
- **GIVEN** the Musician "Kevin Crawford"
- **WHEN** alice names "Kevin Crawford" among another Musician's bands
- **THEN** the answer is 409 and nothing is stored

#### Scenario: Its own name
- **WHEN** alice names "michael mcgoldrick" among the bands of "Michael McGoldrick"
- **THEN** the answer is 400

#### Scenario: Bad years
- **WHEN** alice sends a band with the years 2008 to 2003, or a year that is not one
- **THEN** the answer is 400 with the message a Band's members get, and the bands are unchanged

#### Scenario: Unknown Artist or no Account
- **WHEN** the request names no Artist, or is sent without an Account
- **THEN** the answer is 404, or 401
