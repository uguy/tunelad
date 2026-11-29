## ADDED Requirements

### Requirement: Tune page lists the Tracks where it is heard
The Tune detail page SHALL show a *Heard in* section listing the Tracks that contain the Tune in a resolved Performance. Each entry SHALL show the Track title as a link to the Track, its Artist and Album when known, the start offset as `m:ss`, and a *Play from m:ss* link to `/tracks?play=<id>&t=<seconds>`. A Catalogue Track SHALL show *No audio yet* instead of the play link. The section SHALL be omitted when no Track contains the Tune. It SHALL load a page at a time, with a *Load more* button while more pages exist, and reload the pages already loaded on a live update of Performances, Tracks, Albums or Tunes. Links SHALL be keyboard accessible, the play link SHALL name its Track for screen readers, and colours SHALL come from theme tokens.

#### Scenario: Heard in two Tracks
- **GIVEN** two Tracks contain "The Kesh", one starting it at 1:35
- **WHEN** a visitor opens the Tune page
- **THEN** both Tracks are listed with Artist, Album and start offset
- **AND** the first has a *Play from 1:35* link to `/tracks?play=<id>&t=95`

#### Scenario: Catalogue Track
- **GIVEN** a Catalogue Track contains the Tune
- **WHEN** a visitor opens the Tune page
- **THEN** the entry shows *No audio yet* and no play link

#### Scenario: Never recorded
- **GIVEN** no Track contains the Tune
- **WHEN** a visitor opens the Tune page
- **THEN** there is no *Heard in* section

#### Scenario: Load more
- **GIVEN** more Tracks than one page contain the Tune
- **WHEN** a visitor activates *Load more*
- **THEN** the next Tracks are appended and the button disappears after the last page
