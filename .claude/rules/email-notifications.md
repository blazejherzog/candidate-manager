---
paths:
  - "cm-notification/**"
  - "cm-app/src/test/java/com/candidate_manager/notification/**"
  - "**/db/migration/*email*"
  - "docker-compose.yaml"
---

# E-mail notifications (`cm-notification`)

- Every in-app notification also gets an `email_delivery` row in the same transaction (`NotificationService.notify`).
  E-mail is an extra channel: the notification under the bell is the source of truth.
- `EmailNotificationScheduler` (every minute, `email-notifications.*`) claims the pending rows of recipients whose
  oldest pending row is older than `collect-window` (5 min), with `FOR UPDATE SKIP LOCKED` and a lease
  (`claimed_until`), so a burst of matches becomes one e-mail and two instances never send the same rows. Reading the
  account, rendering and SMTP run outside any transaction; each outcome is stored in a short transaction, only for rows
  still `PENDING`.
- Delivery is at least once: a crash after SMTP accepted the message and before `SENT` is stored sends it again after
  the lease expires. Losing an e-mail is worse than a rare duplicate. Failures (SMTP, Keycloak) are retried up to
  `max-attempts`, then `FAILED`; finished rows are deleted after `retention` (30 days).
- Recipients: the address and its confirmation come from Keycloak (`UserAccountDirectory`, implemented by `cm-auth`
  through the Admin API) at sending time. Unknown accounts and unconfirmed addresses are `SKIPPED`, never mailed.
- Preference: one switch per user (`email_preference`, missing row = on), `GET`/`PUT /api/notifications/email-settings`.
  Setting an absolute value needs no version: the user only overwrites their own choice. Account notifications
  (`EMPLOYER_VERIFIED`, `EMPLOYER_REJECTED`) are sent even when the switch is off; the others are `SKIPPED`.
- Content: Polish, HTML and text from Thymeleaf templates in `cm-notification/src/main/resources/email`, rendered by a
  standalone `TemplateEngine` (not the web starter). Values typed by users (company, position) go only through
  `th:text`, which escapes them; never `th:utext`. Records are read with accessor calls (`item.text()`): OGNL does not
  know record accessors. Links point to `email-notifications.frontend-url`; match links use `/matches/{id}`, which the
  frontend redirects by role.
- SMTP comes from `spring.mail.*` (`SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD`); locally Mailpit from
  `docker-compose.yaml` (UI http://localhost:8025, nothing leaves the machine). Tests use a Mailpit container and read
  what was really sent through its API; the scheduler is disabled and tests call `sendPendingEmails()`.
- Operations alerts (`messaging.md`) reuse the same `JavaMailSender` and sender address but are sent directly, outside
  the `email_delivery` queue, to `OPERATIONS_ALERT_EMAIL`.
