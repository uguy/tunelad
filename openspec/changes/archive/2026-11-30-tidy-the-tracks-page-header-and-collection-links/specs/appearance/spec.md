## MODIFIED Requirements

### Requirement: Collections navigation
The tracks page SHALL link to the user's collections: Favourites and Playlists, and nothing else, as a segmented
control whose segments are visibly bounded at rest (not plain text) and keep their labels at 4.5:1 contrast. A segment
for the page being shown SHALL be marked as current (`aria-current="page"`) and styled apart from the others. The
Upload action (or the log-in link for an anonymous user) SHALL sit on the same row as the page title, vertically
centred on it. The search field SHALL be quieter than the Track cards: no full pill shape, with the same behaviour as
before. Colours SHALL come from theme tokens. The application SHALL have no Albums page: `/tracks/albums` is an unknown
page.

#### Scenario: Collection links
- **WHEN** the user opens `/tracks`
- **THEN** the collections navigation links to `/tracks/favourites` and `/tracks/playlists`
- **AND** each link is a visibly bounded segment
- **AND** it has no Albums link

#### Scenario: Current collection
- **GIVEN** the collection segments are shown for a page that is one of the collections
- **THEN** that segment has `aria-current="page"` and the other does not

#### Scenario: Upload next to the title
- **GIVEN** a logged-in user
- **WHEN** the user opens `/tracks` on a wide viewport
- **THEN** the Upload link is on the same row as the title "Tracks", vertically centred on it

#### Scenario: Header on a phone
- **GIVEN** the viewport is 360 px wide
- **WHEN** the user opens `/tracks`
- **THEN** the title, Upload and the collection segments fit without horizontal scrolling

#### Scenario: Albums page is gone
- **WHEN** the user opens `/tracks/albums`
- **THEN** the application shows its not-found page
