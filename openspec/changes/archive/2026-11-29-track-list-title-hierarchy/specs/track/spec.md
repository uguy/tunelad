## ADDED Requirements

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
