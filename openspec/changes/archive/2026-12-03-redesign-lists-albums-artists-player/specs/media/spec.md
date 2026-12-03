# Spec Delta

## ADDED Requirements

### Requirement: The player bar shows the waveform
The player bar SHALL show the loaded Track's waveform, 28px tall, in place of the progress line: the played part highlighted, a faint tick at the start of each Performance, and the elapsed time and duration on either side. It SHALL be a seek control (click, drag, keys; see "The waveform is a slider"). While the waveform is not `READY` the bar SHALL show a thin progress line instead. On a phone the bar SHALL show the Track, play and pause, and the waveform as a thin line.

#### Scenario: Waveform in the bar
- **GIVEN** a Track with a `READY` waveform is playing
- **THEN** the player bar shows its waveform with the played part highlighted

#### Scenario: Seek from the bar
- **GIVEN** a 200-second Track is loaded
- **WHEN** the user clicks the bar's waveform at half its width
- **THEN** playback continues from about 100 seconds



#### Scenario: Waveform pending
- **GIVEN** the waveform of the loaded Track is `PENDING`
- **THEN** the bar shows a thin progress line, and the waveform once it is announced as computed

### Requirement: The waveform is a slider
The player bar's waveform SHALL be a `role=slider` named "Seek" with an `aria-valuetext` such as "1:24 of 4:12, tune 1 Drowsy Maggie" and a visible focus ring. Left and right arrows SHALL move five seconds, and PageUp and PageDown to the previous and next Performance's start.

#### Scenario: Keyboard seek
- **WHEN** the waveform control is focused and the user presses the right arrow
- **THEN** playback moves forward by five seconds

#### Scenario: Jump between Tunes
- **GIVEN** the second of two Performances starts at 2:04 and playback is at 1:24
- **WHEN** the waveform control is focused and the user presses PageDown
- **THEN** playback continues from 2:04

#### Scenario: Spoken value
- **GIVEN** a Track of 4:12 playing its first Tune "Drowsy Maggie" at 1:24
- **THEN** the control's value text is "1:24 of 4:12, tune 1 Drowsy Maggie"

### Requirement: Open the Track from the player bar
Activating the title or artwork of the player bar SHALL open the Track page of the loaded Track; its Artist name SHALL open the Artist page. Both SHALL be links reachable by keyboard, and playback SHALL continue.

#### Scenario: Open the Track
- **GIVEN** "Knees Up" is playing
- **WHEN** the user activates its title in the player bar
- **THEN** the browser goes to the page of "Knees Up" and playback continues

#### Scenario: Open the Artist
- **WHEN** the user activates the Artist name in the player bar
- **THEN** the browser goes to that Artist's page

### Requirement: Serve an Artist's photo
The system SHALL keep an Artist's photo in the same store as Album covers, under a key that no Album can have, and serve it with `GET /api/artists/{id}/photo`, without authentication, with the content type it was stored with, `X-Content-Type-Options: nosniff`, and a cache validator. It SHALL respond 404 when the Artist has none.

#### Scenario: Photo served
- **GIVEN** an Artist with a stored PNG photo
- **WHEN** a client sends `GET /api/artists/{id}/photo`
- **THEN** the response is 200 with `Content-Type: image/png` and `X-Content-Type-Options: nosniff`

#### Scenario: Replaced photo
- **GIVEN** an Artist's photo is replaced
- **THEN** the next `GET` serves the new image

#### Scenario: No photo
- **WHEN** a client asks for the photo of an Artist that has none
- **THEN** the response is 404

#### Scenario: Photo goes with the Artist's record only
- **WHEN** an Account removes an Artist's photo
- **THEN** the stored image is deleted

## MODIFIED Requirements

### Requirement: Seek within the track
The player bar SHALL offer its waveform as the control showing the playback position, which the user can drag or click to seek. The Track page SHALL show the Track's large waveform: the played part is highlighted for the loaded track, and clicking a point seeks there, or starts a track that is not loaded at that point. A waveform not `READY` SHALL show a flat placeholder that seeks the same way. Track rows in lists SHALL NOT show a waveform.

#### Scenario: Seek with the progress control
- **GIVEN** a 200-second track is playing
- **WHEN** the user clicks the middle of the player bar's waveform
- **THEN** playback continues from about 100 seconds

#### Scenario: Seek by clicking the waveform of the loaded track
- **GIVEN** a 200-second track "Knees Up" is playing and its page is open
- **WHEN** the user clicks the page's waveform at three quarters of its width
- **THEN** playback continues from about 150 seconds
- **AND** the first three quarters of the waveform are highlighted as played

#### Scenario: Start another track from its waveform
- **GIVEN** "Knees Up" is playing and the page of "Reel", a 100-second track, is open
- **WHEN** the user clicks the "Reel" waveform at half its width
- **THEN** the player loads "Reel" and plays it from about 50 seconds

#### Scenario: Waveform still pending
- **GIVEN** the waveform of "Reel" is `PENDING`
- **WHEN** the page of "Reel" is shown
- **THEN** it shows a flat placeholder bar in place of the waveform
