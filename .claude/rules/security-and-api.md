---
paths:
  - "**/web/**/*.java"
  - "cm-app/src/main/java/com/candidate_manager/security/**"
  - "cm-auth/**"
  - "cm-candidate/**"
  - "docker-init-keycloak/**"
  - "cm-app/src/test/java/com/candidate_manager/auth/**"
---

# Security and API

- Realm roles: `CANDIDATE`, `RECRUITER` (`UserRole` in `cm-auth`) and `ADMIN` (employer verification), which is
  assigned only in Keycloak, never through registration. Users must confirm their e-mail address before the first
  login (realm `verifyEmail`); a recruiter also needs it confirmed to request employer verification. Users register themselves through
  `POST /api/auth/register/candidate` and `POST /api/auth/register/recruiter`; the role comes from the
  endpoint, never from the request body.
- Clients: `cm-backend` (confidential; API audience and service account for the Admin API, which in
  Keycloak 26.8 requires the `kc-admin-api` client scope) and `cm-web` (public; user login).
- The API accepts only tokens with audience `cm-backend`. `realm_access.roles` are mapped to `ROLE_<name>`,
  so use `@PreAuthorize("hasRole('RECRUITER')")`. All endpoints except registration
  (listed in `PublicEndpoint`) and `GET /actuator/health/**` require a token; an invalid token is rejected (401)
  everywhere. Actuator exposes only `health` without details: liveness, and readiness with the database only, because
  the outbox keeps events while RabbitMQ is down. Every other `/actuator/**` path is denied in `SecurityConfig` even
  with a token.
- Registration is not transactional across Keycloak calls, and a timeout does not say whether Keycloak created the
  user. Every registration therefore gets a random `registrationId`: a `pending_registration` row is stored before
  Keycloak is called, the user gets it as the admin-only attribute `registrationId`, and the row is deleted in the
  transaction that completes the registration (with `CandidateRegisteredEvent`). On failure the user carrying that id is
  deleted at once; a conflict (409) deletes nothing. `IncompleteRegistrationCleanup` runs every minute for rows older
  than 2 minutes (a registration takes at most about 35 s): it deletes the user carrying the id, or keeps checking for
  1 hour in case Keycloak creates the user late. The cleanup locks rows with `FOR UPDATE SKIP LOCKED` and completion
  deletes the same row, so exactly one of them wins; a registration completed too late answers 503.
- Registration is rate limited before anything else runs (only Bean Validation of the body comes first):
  `RegistrationRateLimiter` counts attempts in fixed one-hour windows in `registration_attempt`, one atomic upsert per
  key, with limits under `registration.rate-limit.*`:
  - `ip:<address>`: an IPv4 address (an IPv4-mapped IPv6 address counts as the IPv4 one), or the canonical /64 prefix of
    an IPv6 address (`ip:2001:db8:1:2::/64`), because one client usually holds a whole /64. Only IP literals are
    accepted (character and length check first, never a DNS lookup); anything else counts as `ip:invalid`.
  - `email:<SHA-256 of the trimmed, lower-cased e-mail>`, never the plain e-mail. The hash is unsalted, so it is
    pseudonymous rather than anonymous (a known address can be checked against it); this is accepted because rows live
    for one day only.
  - `global`, a safety limit for all registrations.
- Exceeding a limit answers 429 with `Retry-After` (seconds until the window ends) and rolls the increments back, so
  rejected attempts do not use up the e-mail or global limit; allowed attempts count whether the registration succeeds
  or not. Windows older than one day are deleted by a scheduled cleanup. The `local` profile allows 1000 attempts per
  address, because local development registers everything from 127.0.0.1.
- The client address is `request.getRemoteAddr()`. With `server.forward-headers-strategy: native` Tomcat replaces it
  with the `X-Forwarded-For` value only for requests coming from `server.tomcat.remoteip.internal-proxies`, set from
  `TRUSTED_PROXIES` (a regular expression) and empty by default, so no address is trusted and the header is ignored.
  Production sets `TRUSTED_PROXIES` to the addresses of its proxy or load balancer (public ones too), and that proxy
  must overwrite `X-Forwarded-For` instead of appending to what the client sent.
- Never delete a Keycloak user found by username or email after an ambiguous failure: a timeout can hide a 409, and the
  user would belong to someone else. Only the `registrationId` attribute identifies users of this registration.
- Candidate registration publishes `CandidateRegisteredEvent`; `cm-candidate` consumes it and creates the
  candidate profile (`candidate`, linked to the Keycloak user by the unique `user_id`). Recruiter
  registration publishes `RecruiterRegisteredEvent`; `cm-employer` creates the employer profile from it.
- Realm hardening (`cm-realm-realm.json`): users cannot change their email, first name or last name in the Keycloak
  account console (declarative user profile, editable by `admin` only), because `candidate.email` is a unique copy
  and the candidate profile owns the names; recruiters cannot change their name either (the employer profile holds
  company data, not the name); brute force protection locks a user for 60 s (growing up to 15 min) after 5 failed logins.
  Direct access grants on `cm-web` exist only for local curl and must be disabled in production.
- Errors are returned as `ProblemDetail`. `ApiExceptionHandler` (`cm-app`) adds `errors[]` (`field`, `message`)
  to validation errors (request body, query parameters) and to unreadable bodies with a known JSON path (e.g. an unknown
  enum value at `workModes[0]`), maps optimistic locking failures to 409 and query or transaction timeouts to 503;
  module handlers map only their domain exceptions. Checks needing other modules (unknown catalog ids) use the same
  `errors[]` shape.
