## MODIFIED Requirements

### Requirement: Comments in the UI
The UI SHALL show, on the Tune and Set detail pages and in a Track's expanded details in the tracks list, the Comments of the subject with author and date, oldest
first. A signed-in Account SHALL see an *Add a comment* button under the list, which reveals the form to post; the form SHALL be hidden until then. Revealing the form SHALL move focus to its text field. The form SHALL close, and focus SHALL return to the button, after a successful post or when the Account cancels; a refused post SHALL keep the form open with the typed text. A signed-in Account SHALL also see edit and delete actions on its own Comments (all Comments
for an Administrator); an anonymous visitor SHALL see the Comments and an invitation to sign in, without the button or the form. The Comments list SHALL stay visible while the form is open. The section SHALL be
keyboard operable and labelled for assistive technology, and use theme tokens.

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
- **GIVEN** alice is signed in and has expanded a Track in the tracks list
- **WHEN** she reveals the form, types "Lovely flute" and submits
- **THEN** the Comment appears in the list, the form is closed and focus is on the *Add a comment* button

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
