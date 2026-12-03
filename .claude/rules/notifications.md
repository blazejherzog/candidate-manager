---
paths:
  - "cm-notification/**"
  - "cm-app/src/test/java/com/candidate_manager/matching/MatchLifecycle*"
  - "cm-app/src/test/java/com/candidate_manager/notification/**"
  - "**/db/migration/*notification*"
---

# Notifications (`cm-notification`)

- In-app, plus e-mail (`email-notifications.md`). Created from `MatchProposedEvent` (candidate), `CandidateInterestedEvent` (recruiter),
  `RecruiterRespondedEvent` (candidate: confirmed or declined), the meeting events (`meetings.md`) and
  `EmployerVerificationDecidedEvent` (recruiter; no match, so match fields are empty), each by an
  idempotent consumer (`cm-notification.<event>`); `(source_event_id, recipient_user_id)` is unique as a second guard,
  because `MeetingScheduledEvent` notifies both sides.
- A notification stores its type, recipient (JWT `sub`), match and hiring request ids and the position and company
  names at the time of the event. The frontend builds the text from the type, so the stored data stays language free.
- `GET /api/notifications` (own, newest first, at most 50 per page), `GET /api/notifications/unread-count`,
  `POST /api/notifications/{id}/read`, `POST /api/notifications/read-all`; another user's notification answers 404.
  Any role may use them. The frontend polls the unread count every 30 s; push (SSE or WebSocket) is a later option.
- Polish texts agree in grammatical gender. When the company is the subject, it is "Firma „X”" with feminine verbs
  ("jest zainteresowana", "potwierdziła"); without a company name (null or blank) it is "Pracodawca" with masculine
  verbs. "Kandydat" is a noun and keeps its own masculine agreement. The e-mail (`NotificationEmailContent`) and the
  in-app text (frontend `notificationText.ts`) are identical for every type; both test suites check the same table of
  expected texts, so change both sides together.
