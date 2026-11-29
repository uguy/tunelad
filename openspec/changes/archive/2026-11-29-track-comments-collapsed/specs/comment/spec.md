## ADDED Requirements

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

## MODIFIED Requirements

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
