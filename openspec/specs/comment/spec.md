# comment Specification

## Purpose
Let Accounts comment on Tracks, Tunes and Sets: public to read, flat plain text, changed only by the author or an Administrator, and removed with the Track.

## Requirements

### Requirement: Read comments on a subject
The system SHALL return, on `GET /api/tracks/{id}/comments`, `GET /api/tunes/{id}/comments` and
`GET /api/sets/{id}/comments`, the Comments left on that Track, Tune or Set as a JSON array, oldest first, each with
its `id`, `text`, `authorId`, `authorName`, `createdAt` and `editedAt` (null when never edited). The endpoints SHALL
answer to anonymous requests. A subject that does not exist SHALL answer 404 Not Found.

#### Scenario: Anonymous reader
- **GIVEN** alice commented "Lovely flute" on the Track "Knees Up"
- **WHEN** an anonymous client requests `GET /api/tracks/{id}/comments`
- **THEN** the response is 200 with one Comment whose text is "Lovely flute" and whose authorName is alice's

#### Scenario: Oldest first
- **GIVEN** alice commented "First" and then bob commented "Second" on a Tune
- **WHEN** a client requests `GET /api/tunes/{id}/comments`
- **THEN** "First" is listed before "Second"

#### Scenario: Unknown subject
- **WHEN** a client requests `GET /api/sets/unknown/comments`
- **THEN** the response is 404 Not Found

### Requirement: Post a comment
The system SHALL let an authenticated Account post a Comment with `POST /api/{tracks|tunes|sets}/{id}/comments` and a
JSON body `{"text": "..."}`, answering 201 Created with the Comment. The text is plain text: it SHALL be trimmed,
SHALL NOT be blank, SHALL NOT exceed 2000 characters, and SHALL be shown verbatim, never interpreted as markup. An
invalid text SHALL answer 400 Bad Request, an unknown subject 404 Not Found and an unauthenticated request 401
Unauthorized.

#### Scenario: Post on a Set
- **GIVEN** alice is authenticated and the Set "Kesh and Morrison's" exists
- **WHEN** alice sends `POST /api/sets/{id}/comments` with `{"text": "  Great pairing "}`
- **THEN** the response is 201 Created with the text "Great pairing" and alice as author
- **AND** `GET /api/sets/{id}/comments` lists it

#### Scenario: Blank text
- **WHEN** alice posts the text "   "
- **THEN** the response is 400 Bad Request and nothing is stored

#### Scenario: Text too long
- **WHEN** alice posts a text of 2001 characters
- **THEN** the response is 400 Bad Request

#### Scenario: Markup is not interpreted
- **WHEN** alice posts `<b>hi</b>` and the Tune page lists it
- **THEN** the page shows the characters `<b>hi</b>` as text

#### Scenario: Anonymous post
- **WHEN** a client without a session or token sends `POST /api/tracks/{id}/comments`
- **THEN** the response is 401 Unauthorized

### Requirement: Edit and delete a comment
The system SHALL let the author of a Comment, or an Administrator, edit its text with `PATCH /api/comments/{id}` (same
text rules as posting; it sets `editedAt`) and delete it with `DELETE /api/comments/{id}` (204 No Content). Any
other Account SHALL get 403 Forbidden, an unauthenticated request 401 Unauthorized and an unknown Comment 404 Not
Found.

#### Scenario: Author edits
- **GIVEN** alice posted a Comment
- **WHEN** alice sends `PATCH /api/comments/{id}` with a new text
- **THEN** the response is 200 with the new text and a non-null `editedAt`

#### Scenario: Administrator deletes
- **GIVEN** alice posted a Comment and bob is an Administrator
- **WHEN** bob sends `DELETE /api/comments/{id}`
- **THEN** the response is 204 No Content and the Comment is no longer listed

#### Scenario: Another Account is refused
- **GIVEN** alice posted a Comment
- **WHEN** carol, who is not an Administrator, sends `DELETE /api/comments/{id}`
- **THEN** the response is 403 Forbidden and the Comment is still listed

### Requirement: Comments leave with their subject
The system SHALL delete every Comment on a Track when that Track is deleted.

#### Scenario: Track deleted
- **GIVEN** the Track "Knees Up" has two Comments
- **WHEN** the Track is deleted
- **THEN** its Comments no longer exist

### Requirement: Comments in the UI
The UI SHALL show, on the Tune and Set detail pages, the Comments of the subject with author and date, oldest first, and a signed-in Account SHALL see an *Add a comment* button under the list, which reveals the form to post; the form SHALL be hidden until then. Revealing the form SHALL move focus to its text field. The form SHALL close, and focus SHALL return to the button, after a successful post or when the Account cancels; a refused post SHALL keep the form open with the typed text. A signed-in Account SHALL also see edit and delete actions on its own Comments (all Comments for an Administrator); an anonymous visitor SHALL see the Comments and an invitation to sign in, without the button or the form. The Comments list SHALL stay visible while the form is open. The section SHALL be keyboard operable and labelled for assistive technology, and use theme tokens.

In the tracks list, each Track card SHALL show a `Comments (N)` toggle with the number of Comments of the Track, visible while the card is collapsed and while it is expanded. The Track's Comments and the form SHALL be hidden until the toggle is activated, which SHALL reveal them with the same behaviour as above; activating it again SHALL hide them. The toggle SHALL be a button reachable by keyboard that exposes whether it is open. The count SHALL follow Comments posted or deleted by anyone while the list is displayed.

#### Scenario: Anonymous visitor
- **GIVEN** a Tune has a Comment
- **WHEN** an anonymous visitor opens the Tune page
- **THEN** the Comment is shown, there is no post form and no *Add a comment* button, and a sign-in link is offered

#### Scenario: Form hidden by default
- **GIVEN** alice is signed in and opens a Tune page
- **THEN** the Comments are listed, an *Add a comment* button is shown, and there is no text field

#### Scenario: Revealing the form
- **GIVEN** alice is signed in and the form is hidden
- **WHEN** she activates *Add a comment*
- **THEN** the form is shown, the text field has focus, and the list is still visible

#### Scenario: Posting
- **GIVEN** alice is signed in, has expanded a Track in the tracks list and opened its Comments
- **WHEN** she reveals the form, types "Lovely flute" and submits
- **THEN** the Comment appears in the list, the count goes up by one, the form is closed and focus is on the *Add a comment* button

#### Scenario: Cancelling
- **GIVEN** alice has revealed the form and typed some text
- **WHEN** she activates *Cancel*
- **THEN** the form is closed, the text is discarded and focus is on the *Add a comment* button

#### Scenario: Refused post
- **GIVEN** alice has revealed the form and the server refuses her text
- **WHEN** she submits
- **THEN** the form stays open with her text and the error is shown

#### Scenario: Own actions only
- **GIVEN** alice is signed in and the page lists her Comment and bob's
- **THEN** edit and delete are offered on hers only

#### Scenario: Count on a collapsed card
- **GIVEN** a Track has two Comments
- **WHEN** a visitor opens the tracks list
- **THEN** the Track's card shows `Comments (2)`, and neither the Comments nor a text field are shown

#### Scenario: Opening the thread
- **GIVEN** a Track card shows `Comments (2)`
- **WHEN** the visitor expands the card and activates the `Comments (2)` toggle with the keyboard
- **THEN** the two Comments are listed, the toggle is marked open, and a signed-in Account can reach *Add a comment* by keyboard

#### Scenario: Count follows live changes
- **GIVEN** the tracks list shows `Comments (2)` for a Track
- **WHEN** another Account posts a Comment on it
- **THEN** the card shows `Comments (3)` without a reload

### Requirement: Count the Comments of several Tracks
The system SHALL return, for a list of Track ids given in one request, the number of Comments on each Track, readable by anyone. A Track without Comments SHALL be reported with a count of 0, and an unknown id SHALL be reported with a count of 0 rather than refused. The list SHALL be limited to 100 ids; a longer list or a missing list SHALL be refused as a bad request.

#### Scenario: Counts for a page of Tracks
- **GIVEN** track A has two Comments and track B has none
- **WHEN** a visitor requests the counts for A and B
- **THEN** the response gives 2 for A and 0 for B

#### Scenario: Unknown Track
- **WHEN** a visitor requests the counts for an id that is no Track
- **THEN** the response gives 0 for it

#### Scenario: Too many ids
- **WHEN** a visitor requests the counts for more Tracks than a page holds
- **THEN** the request is refused as a bad request

### Requirement: Comment actions in a menu
The UI SHALL offer "Edit" and "Delete" of a Comment, to its author or an Administrator only, as items of a menu opened by
a button on the Comment, "Delete" last and in the danger colour, in the same way as the actions of a Track card. The
menu button SHALL be named after the Comment's author, SHALL be operable by keyboard, and its items SHALL keep the
accessible names "Edit comment by {author}" and "Delete comment by {author}".

#### Scenario: Menu on own Comment only
- **GIVEN** alice is signed in and the page lists her Comment and bob's
- **THEN** her Comment has an actions menu offering "Edit" and "Delete"
- **AND** bob's Comment has none

#### Scenario: Edit from the menu
- **GIVEN** alice is signed in and sees her Comment
- **WHEN** she opens its actions menu and chooses "Edit"
- **THEN** the edit form opens with the Comment's text

#### Scenario: Delete from the menu
- **GIVEN** alice is signed in and sees her Comment
- **WHEN** she opens its actions menu and chooses "Delete"
- **THEN** the Comment is deleted as before
