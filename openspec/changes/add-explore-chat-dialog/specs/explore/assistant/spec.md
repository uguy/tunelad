## MODIFIED Requirements

### Requirement: Question box on the Explore page
The UI SHALL offer a chat dialog on `/explore` when the assistant is enabled: a panel beside the Dashboards that keeps the conversation as a thread of turns, each turn showing the Account's Question and its answer. A turn SHALL show the queue position while it waits, the answer as it streams in, and a Cancel button while it is queued or answering, and SHALL render the answer with the same components, theme tokens and text alternatives as the Dashboards, or as plain text when the answer is text. The dialog SHALL offer example Questions while the thread is empty. Each Question SHALL be answered on its own: the thread is a display, and no earlier Question, answer or program is sent to the assistant. The thread SHALL be kept in memory only: it is neither stored in the browser nor on the server, and is forgotten when the Account leaves `/explore` or reloads.

#### Scenario: Ask from the page
- **GIVEN** the assistant is enabled
- **WHEN** an Account submits a Question in the dialog
- **THEN** a turn with the Question is added to the thread, progress is shown in it, a Cancel button is available, and the answer renders progressively as it arrives

#### Scenario: Earlier answers stay
- **GIVEN** a thread with one answered turn
- **WHEN** the Account asks a second Question
- **THEN** the first turn stays on screen unchanged, and the second turn is added after it

#### Scenario: A follow-up button asks in the thread
- **GIVEN** an answer with a follow-up button
- **WHEN** the Account activates it
- **THEN** its text is added to the thread as a new Question and answered on its own

#### Scenario: Questions are independent
- **GIVEN** a thread with earlier turns
- **WHEN** the Account asks a Question
- **THEN** the request carries only that Question's text (and, for a repair, its program and errors), never an earlier turn

#### Scenario: One Question at a time
- **GIVEN** a turn is queued or answering
- **WHEN** the Account looks at the composer
- **THEN** it cannot send another Question until that turn has ended or been cancelled

#### Scenario: Repair and fallback stay in their turn
- **GIVEN** an answer whose program the parser rejects
- **WHEN** the repair runs, or is rejected too
- **THEN** that turn shows "Checking the answer…" and then the repaired answer or the plain-text fallback, and the other turns are unchanged

#### Scenario: The thread is forgotten
- **GIVEN** a thread with turns
- **WHEN** the Account leaves `/explore` and comes back, or reloads
- **THEN** the thread is empty, and nothing about it was stored

#### Scenario: Hidden when the assistant is off
- **GIVEN** the assistant is not enabled
- **WHEN** an Account opens `/explore`
- **THEN** no dialog and no button to open it are shown

## ADDED Requirements

### Requirement: The chat dialog is accessible and usable beside a Dashboard
The chat dialog SHALL be operable by keyboard alone, name its regions, announce progress and new answers politely to assistive technology without moving the focus, and use theme tokens only. On a wide screen it SHALL NOT be modal, so the Dashboard beside it stays readable and usable; on a narrow screen it SHALL open as a modal drawer that traps the focus, closes with Escape and returns the focus to the button that opened it.

#### Scenario: Keyboard use
- **GIVEN** the dialog is open
- **WHEN** an Account types a Question and presses Enter
- **THEN** the Question is sent, the focus stays in the composer, and a Cancel button, the follow-up buttons and the close button are all reachable with Tab

#### Scenario: Announcements
- **GIVEN** a turn is answering
- **WHEN** its status changes or its answer arrives
- **THEN** the thread, a log region, announces it politely without taking the focus, and a streaming program is not announced piece by piece

#### Scenario: Wide screen
- **GIVEN** a wide viewport
- **WHEN** the dialog is open
- **THEN** the Dashboard stays interactive beside it, and closing the dialog keeps the thread until the Account leaves the page

#### Scenario: Narrow screen
- **GIVEN** a narrow viewport
- **WHEN** an Account opens the dialog
- **THEN** it is a modal drawer: the page behind is inert, Escape closes it and the focus returns to the button that opened it
