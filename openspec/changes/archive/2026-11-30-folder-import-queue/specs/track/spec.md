## ADDED Requirements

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
