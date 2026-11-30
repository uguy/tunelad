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
Activating "Edit" on a track SHALL show a form with its title, description, artist and album, of which only the title is required. Saving SHALL send the edit with the CSRF token and show the updated track in the list as soon as the server accepts it. Cancelling SHALL leave the track unchanged. A rejected edit SHALL show an error and keep the track as it was.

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
The UI SHALL provide an Albums page listing Albums and an Album view listing its Tracks in order, each marked "No audio yet"
when it is a Catalogue Track and linking to its Tunes. Both SHALL be reachable by keyboard and update on Live updates.

#### Scenario: Browse an Album
- **WHEN** the Album view of "At the End of the Day" is opened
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

### Requirement: Track card title hierarchy
The UI track list SHALL show the title of each Track as the most prominent text of its card, larger and bolder than
the rest of the card. Under it, one meta line SHALL give the Track's Owner, Artist, Album and number of Tunes, each
only when known, and under that a one-line preview of the names of the Track's Tunes in order, truncated rather than
wrapped. The Owner SHALL NOT be shown above the title. The preview and the Tune count SHALL be shown once the Track's
Performances are known; a Track with none SHALL show neither. Colours SHALL come from the theme tokens.

#### Scenario: Title first
- **GIVEN** the list shows "Over The Moor To Maggie, Fred Finn's, The Hunter's House" uploaded by Alice Liddell
- **THEN** the card shows the title above the Owner's name
- **AND** the title is larger and bolder than the Owner's name

#### Scenario: Meta line
- **GIVEN** a Track owned by alice with Artist "Altan", Album "Island Angel" and two Performances
- **THEN** its meta line shows "alice", "Altan", "Island Angel" and "2 tunes"

#### Scenario: Missing details are left out
- **GIVEN** a Track with no Artist and no Album
- **THEN** its meta line shows no empty Artist or Album

#### Scenario: Tune preview
- **GIVEN** a Track whose Performances are "Cooley's" then "The Kesh"
- **THEN** the card shows "Cooley's, The Kesh" on one line under the title, without opening "More"

#### Scenario: Unresolved Performance
- **GIVEN** a Track whose second Performance is unresolved, listed as "Mystery Jig"
- **THEN** the preview shows "Mystery Jig" in its place

#### Scenario: Track without Performances
- **GIVEN** a Track with no Set
- **THEN** its card shows no Tune preview and no Tune count

### Requirement: Track card layout
The UI track card SHALL give its content the full width of the card in every state: no column beside the content
SHALL stay empty when the card is expanded. The generated artwork of a Track SHALL be a square of at most 64px in the
header row of the card, next to the play button, from 640px up; under 640px it SHALL be left out so the title keeps
the room. Toggling "More"/"Less" SHALL NOT move the
header row horizontally.

#### Scenario: Details use the full width
- **GIVEN** a Track card opened with "More"
- **THEN** the Performances list and the comments start at the left padding edge of the card, not indented by an artwork column

#### Scenario: Small artwork in the header
- **GIVEN** the track list on a desktop screen
- **THEN** each card shows its artwork as a square of at most 64px in the header row
- **AND** the title starts right after the play button and the artwork, not 160px from the card edge

#### Scenario: Phone
- **GIVEN** the track list on a 375px wide screen
- **THEN** the cards show no artwork, and their details still use the full card width

#### Scenario: No layout jump
- **WHEN** the user opens then closes "More" on a card
- **THEN** the left position of the card's title is the same before and after

### Requirement: Track card Performances grid
The UI track list SHALL show the Performances of a Track, in its *Tunes* list, as aligned columns: position, Tune name
with its Dance type, start offset, key and Identification state. Each of the key and the Identification state SHALL be
shown only when known, and the parts SHALL be separated by layout, never by run-on punctuation. A Performance's notes
SHALL be shown on a second line aligned with its Tune name. The start offset SHALL be a button that plays the Track from
that offset, starting it or moving it when already loaded; a Catalogue Track, which has no audio, SHALL show the offset as
plain text. The Identification state SHALL NOT wrap under the text of the row on a wide screen, and on a narrow screen
the row SHALL reflow to two lines with the Tune name first. Colours SHALL come from the theme tokens.

#### Scenario: Columns
- **GIVEN** a Track whose Performances are "Cooley's" (key Em, offset 0:00) and "The Kesh" (key G, offset 1:35.5)
- **WHEN** a visitor opens "More" on its card
- **THEN** the *Tunes* list shows the position, name, offset and key of each Performance, one row each
- **AND** the offsets and keys of the two rows are vertically aligned

#### Scenario: Separation
- **GIVEN** a Performance with start offset 0:00 and key G
- **THEN** its row reads "starts at 0:00" and "key G" as separate cells, with no punctuation glued to the offset

#### Scenario: Play from the offset
- **GIVEN** a Track with audio whose second Performance starts at 1:35.5
- **WHEN** a visitor activates that Performance's start offset
- **THEN** the Track plays from 1:35.5

#### Scenario: Track already loaded
- **GIVEN** the Track is loaded in the player at 0:10
- **WHEN** a visitor activates a start offset of 1:35.5
- **THEN** playback moves to 1:35.5 and continues

#### Scenario: Catalogue Track
- **GIVEN** a Catalogue Track with Performances
- **THEN** each start offset is plain text, not a button

#### Scenario: Notes alignment
- **GIVEN** a Performance numbered 10 with notes "plays the B part twice"
- **THEN** the notes appear on a line under its row, starting at the Tune name

#### Scenario: Missing details
- **GIVEN** a Performance with no key and no Identification state
- **THEN** its row shows neither an empty key nor a badge

#### Scenario: Narrow screen
- **GIVEN** a viewport of 400px and a Performance with a long Tune name, the key G and the state "Identified from the audio"
- **THEN** the Tune name is on the first line of the row, and the offset, key and badge are together on the second
- **AND** the badge text is not split over two lines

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
The upload page SHALL let the Account choose a directory. Every file of the directory (subfolders included) with a supported audio extension SHALL become a queue item; other files SHALL be ignored and counted in a note. Items SHALL upload one at a time, in the directory's order. Each item SHALL show its status: waiting, uploading with a progress bar, done, cancelled, failed or rejected with the reason, or skipped as a duplicate. A file over 100 MB or of an unsupported format SHALL be rejected before sending with the same message the single upload shows. Each item sends the `albumHint` of its folder name, and `sessionRecording` according to the batch setting and its own override.

#### Scenario: Directory queued
- **GIVEN** alice is on the upload page
- **WHEN** alice chooses a directory with three mp3 files and a `cover.jpg`
- **THEN** three items are queued, the first starts uploading and the others wait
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
- **WHEN** alice imports the directory "Live at Doolin" with files in it
- **THEN** each file is sent with `albumHint` "Live at Doolin", and no `album`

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
