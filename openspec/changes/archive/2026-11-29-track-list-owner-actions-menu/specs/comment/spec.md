## ADDED Requirements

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
