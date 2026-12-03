# Spec Delta

## ADDED Requirements

### Requirement: Add a selection of Tracks to a playlist
When Tracks are selected in a list, "Add to playlist" in the action bar SHALL list the user's playlists, with a way to create one, and SHALL add every selected Track, skipping those already in it, then confirm how many were added and how many were already there.

#### Scenario: Add a selection
- **GIVEN** the user has the playlist "Session tunes", which holds "Reel", and selects "Knees Up", "Reel" and "Jig"
- **WHEN** the user chooses "Add to playlist" then "Session tunes"
- **THEN** "Knees Up" and "Jig" are added and the page says two were added and one was already there

#### Scenario: Create from the selection
- **GIVEN** two selected Tracks
- **WHEN** the user creates the playlist "New" from the action bar
- **THEN** the playlist exists and holds the two Tracks in the list's order
