# Screens

Visual reference for this change: 14 boards drawn on a design canvas, kept here as images (`png/`), standalone HTML
(`html/`, open in a browser) and the original canvas source (`*.dc.html` and `canvas.json`, only renderable in the canvas
tool). The structure follows Spotify's list, album and artist pages; the colours are Tune Lad's dark theme tokens. They show
the intended layout and fields, not code to port. Each screen says which requirements and tasks it serves, so a follow-up
can go from a screen to its spec and back.

Every field shown on these screens is kept in the specs, even those that will mostly be filled in by hand; the only entries
not carried over are "Add to set" (a Set holds Tunes, not Tracks) and the Compact view on a phone (shown as List).

| # | Screen | Requirements (specs/…) | Tasks |
|---|--------|------------------------|-------|
| 1 | ![Tracks, List view](png/Main.png) | track: Tracks are listed as rows; List and Compact views; A row expands to its details | 5.3, 5.4, 5.4b |
| 2 | ![Tracks, Compact view](png/TracksCompact.png) | track: List and Compact views | 5.2, 5.3 |
| 3 | ![Edit a track](png/TrackEdit.png) | track: Edit a track in a drawer; Edit a track from the UI | 6.1, 6.2 |
| 4 | ![Album page](png/Album.png) | track: The Album page; Albums pages; Search the net for an Album; enrichment: Enrich an Album on request and the requirements after it | 9.2, 13.3, 14.1 |
| 5 | ![Select tracks, add to album](png/Selection.png) | track: Select Tracks in a list; Add a selection to an Album; Set the Artist of a selection; playlist: Add a selection of Tracks to a playlist | 5.5, 7.1, 7.2, 7.3 |
| 6 | ![Edit album, attach a selection](png/AlbumEdit.png) | track: Edit an Album in a dialog; Search the net for an Album; Edit an Album; An Album has a cover; Add Tracks to an Album; Arrange the Tracks of an Album; Delete an Album | 4.1 to 4.6, 9.3, 14.1 |
| 7 | ![Bulk import](png/Import.png) | track: Import a directory from the UI | 11.1 to 11.3, 13.9 |
| 8 | ![Albums, cover grid](png/Albums.png) | track: Albums are shown as a cover grid | 9.1 |
| 9 | ![Player bar](png/Player.png) | media: The player bar shows the waveform; Open the Track from the player bar; Previous and next track (existing) | 8.1, 8.2 |
| 10 | ![Track page](png/TrackDetail.png) | track: A Track has its own page; The Track page leads to its Set; Controls can be used by everyone; media: Seek within the track; The waveform is a slider | 8.3, 8.3b |
| 11 | ![Artists list](png/Artists.png) | track: List Artists; Browse Artists in the UI | 3.1, 10.1 |
| 12 | ![Artist page](png/ArtistDetail.png) | track: The Artist page; The Artist's Albums and Tracks; An Artist has details; An Artist has a photo; Search the net for an Artist | 2.1 to 2.7, 3.2, 10.2, 14.2 |
| 13 | ![Complete an artist's details](png/ArtistEdit.png) | track: Edit an Artist's details in a dialog; Details record where they come from; A Band's members have years; Search the net for an Artist; A found bio is credited; enrichment: Enrich an Artist on request; MusicBrainz is a Source…; An Artist has a short bio; A bio is generated when none is found | 2.1 to 2.7, 10.3, 13.1a, 13.4, 13.4b, 14.2 |
| 14 | ![Empty and failed states](png/States.png) | track: Empty and failed states are shown; Delete an Album; media: The waveform is a slider (loading placeholder) | 12.3, 9.3b, 8.3b |

Tunes and Sets lists (tune: Tunes are listed as rows; set: Sets are listed as rows, tasks 12.1 and 12.2) reuse screens 1 and 2.

The "Search the net" button is drawn on boards 4, 6, 12 and 13 (with the result banner on board 4 and the *found · source* marks
on board 12 and 13). The "Add an album" page, which gets the same choice, is not drawn.

The mockups carry two simplifications to read past: the top navigation of boards 1 to 8 lacks the *Artists* entry that
boards 9 to 13 show (the entry is part of task 10.1), and the sample data (artists, albums, tunes) is made up for layout.
