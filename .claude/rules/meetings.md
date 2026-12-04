---
paths:
  - "cm-meeting/**"
  - "cm-integration/src/main/java/com/candidate_manager/integration/calendar/**"
  - "cm-app/src/test/java/com/candidate_manager/meeting/**"
  - "cm-app/src/test/java/com/candidate_manager/integration/calendar/**"
  - "**/db/migration/*meeting*"
---

# Meetings (`cm-meeting`) and the recruiter's calendar (`cm-integration`)

- Starts after `RECRUITER_CONFIRMED`. `cm-meeting` checks the match through `MatchDirectory.findConfirmedMatch`
  (implemented by `cm-matching`); another user's or an unconfirmed match answers 404.
- One `meeting_proposal` per match (`UNIQUE (match_id)`), with 1–5 `meeting_slot` rows of 30, 45 or 60 minutes, in the
  future and at most 60 days ahead, not overlapping. States: `AWAITING_CANDIDATE` -> `SCHEDULING` -> `SCHEDULED`;
  `SCHEDULING` -> `AWAITING_CANDIDATE` (chosen date taken, others left) or `NEEDS_NEW_SLOTS` (none left, or scheduling
  gave up). The recruiter can replace the dates in `AWAITING_CANDIDATE` and `NEEDS_NEW_SLOTS` (kept dates keep their
  ids), and in `SCHEDULED` (moving the meeting) and `CANCELLED` (proposing again), where every date gets a new id so a
  new calendar event never reuses the `transactionId` of the old one (`meeting_slot` start uniqueness is deferred to
  commit for this). Every change and choice sends the `version` the client saw (409 otherwise; `@Version` for overlaps).
- Changing a `SCHEDULED` meeting, only before it starts (409 after, and during `SCHEDULING`): the recruiter moves it
  (new dates, `MeetingProposedEvent` with `rescheduled = true`) or cancels it; the candidate cancels it or asks for
  another date (`NEEDS_NEW_SLOTS` with `rescheduleRequestedAt`, the chosen date marked taken). Cancelling keeps the
  chosen date for display and sets `cancelledBy`, `cancelledAt` and an optional reason (at most 500 characters, shown to
  both sides). `CANCELLED` is final until the recruiter proposes new dates.
- The calendar event of a changed meeting is cancelled later, never inside the transaction: the change enqueues a
  `meeting_calendar_cancellation` row (unique per event) in the same transaction, and `MeetingCalendarCancellationService`
  (run by the same scheduler, before scheduling) claims rows with `FOR UPDATE SKIP LOCKED` and a lease, calls
  `POST /me/events/{id}/cancel` with a comment (Outlook sends the candidate a cancellation; 404 counts as done) and marks
  the row `DONE`. A disconnected or revoked calendar marks it `ABANDONED` (the event stays); failures are retried up to
  `meeting.scheduling.max-attempts`, then `ABANDONED`. While a row is pending, scheduling does not treat its event
  (`meeting_key` = the old chosen slot id) as busy, so the candidate can pick the same time again.
- Free dates: `GET .../meeting/free-slots` reads busy periods and working hours from the recruiter's calendar
  (`RecruiterCalendar` port) for the next 21 calendar days and offers every 30 minutes within working hours on the first
  10 working days from tomorrow (`FreeSlotFinder`). Without working hours in Outlook: Monday–Friday 9–17 Europe/Warsaw.
  Without a connected calendar the list is empty and the recruiter types dates by hand.
- Choosing a date: without a connected calendar it is `SCHEDULED` at once, in the app only. With a calendar it becomes
  `SCHEDULING`; `MeetingSchedulingScheduler` (every 10 s) claims such proposals with `FOR UPDATE SKIP LOCKED` and a
  lease (`scheduling_claimed_until`), checks outside any transaction that the date is still free, creates the event
  with the candidate as attendee (Outlook sends the invitation; Teams link when the account allows it) and applies the
  result in a short transaction, only if the proposal is still `SCHEDULING` with the same chosen date.
- Idempotency of the external call: the event carries `transactionId` = chosen slot id, so Graph does not create it
  twice, and a busy period with that `transactionId` (our own event from an attempt that crashed before commit) does
  not count as taken. Calendar failures are retried up to `meeting.scheduling.max-attempts`, then `NEEDS_NEW_SLOTS`.
  A revoked calendar schedules the meeting in the app only (`addedToCalendar = false`).
- Events (`cm.meeting`): `MeetingProposedEvent` (candidate; `MEETING_RESCHEDULED` when `rescheduled`),
  `MeetingScheduledEvent` (both), `MeetingSlotTakenEvent` (candidate), `MeetingNeedsNewSlotsEvent` (recruiter),
  `MeetingCancelledEvent` (the other side than `cancelledBy`), `MeetingRescheduleRequestedEvent` (recruiter), consumed by
  `cm-notification`.
- Calendar connection (`/api/recruiter/calendar`, `RECRUITER`): authorization code flow with PKCE against Microsoft
  identity platform (`common` tenant: work, school and personal accounts), scopes `offline_access User.Read
  Calendars.ReadWrite MailboxSettings.Read`. `state` and the code verifier are stored per recruiter in
  `calendar_authorization` for 10 minutes and deleted when used (`DELETE ... RETURNING`), so a state works once and
  only for the recruiter who started it. The code is redeemed by the backend with the client secret; the browser
  only forwards `code` and `state` from `/calendar/callback`.
- Only the refresh token is stored, encrypted with AES-256-GCM (`microsoft.token-encryption-key`, 32 bytes in Base64
  from the environment); an access token is obtained per operation. A rotated refresh token is stored with a
  compare-and-set on the previous ciphertext: concurrent refreshes keep the first new token, and Microsoft refresh
  tokens stay valid when superseded, so the loser does no harm. `invalid_grant`, 401 or 403 mark the connection
  `RECONNECT_REQUIRED` (only if the rejected token is still the stored one). Disconnecting deletes the row; it does not
  revoke the consent at Microsoft (the user can remove the app in their Microsoft account).
- Without `MICROSOFT_CLIENT_ID`, `MICROSOFT_CLIENT_SECRET`, `MICROSOFT_TOKEN_ENCRYPTION_KEY` and
  `MICROSOFT_REDIRECT_URI` (local default in `application-local.yaml`) the calendar is `NOT_CONFIGURED` and meetings
  work in the app only. Local setup: register an app in Microsoft Entra ID (accounts in
  any organizational directory and personal Microsoft accounts), platform "Web" with redirect URI
  `http://localhost:5173/calendar/callback`, delegated Graph permissions as above, a client secret; generate the key
  with `openssl rand -base64 32`. Never store these values in the repository.
- Tests use `ScriptedRecruiterCalendar` (`@Primary`); the scheduler is disabled and tests call
  `MeetingSchedulingService.scheduleChosenSlots()` and `MeetingCalendarCancellationService.cancelCalendarEvents()`. Graph and the token endpoint are tested with `MockRestServiceServer`.
