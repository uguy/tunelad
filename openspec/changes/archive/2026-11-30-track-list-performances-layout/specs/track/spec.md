## ADDED Requirements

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
