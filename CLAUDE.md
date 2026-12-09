# Candidate Manager

Application that matches candidates with recruiters by skills. A candidate fills in a short profile in the
application (location, skills, optionally education and experience; no CV upload). A recruiter publishes a hiring
request describing who they look for (position, skills, location, optionally education and experience). The backend
finds matching candidates and notifies them; when both sides are interested, the recruiter offers meeting dates from
their calendar.

## Domain
- Candidate profile: city (required), willingness to relocate, accepted work modes (`ONSITE`, `HYBRID`, `REMOTE`),
  skills, optionally education (level and field of study) and total professional experience as a range
  (`NONE`, `LESS_THAN_ONE_YEAR`, `ONE_TO_THREE_YEARS`, `THREE_TO_FIVE_YEARS`, `FIVE_TO_TEN_YEARS`, `MORE_THAN_TEN_YEARS`).
  Skills have no level: verifying the level is the job of the interview.
- Employer profile: company data shown to candidates in notifications. An administrator verifies the company (NIP,
  public VAT register) before the recruiter may publish hiring requests.
- Hiring request: position name, skills, work mode, city and radius in km (not needed for `REMOTE`), optionally minimum
  education level, fields of study (any of them) and minimum experience. Open for 60 days after publication.
- Skills, cities and fields of study come from catalogs: skills from ESCO (Polish labels and synonyms), cities of Poland
  with coordinates, fields of study from ISCED-F. A candidate picks skills from suggestions or types their own; every
  entry is normalized to a canonical catalog skill (free text asynchronously by AI, `claude-haiku-5-5`), and matching
  compares canonical skills only.
- Match rules (all must hold):
  - skills: the candidate has at least 60% of the request's skills (all skills weigh the same; threshold configurable),
  - location: the candidate accepts the request's work mode, and the request is `REMOTE`, or the candidate is willing to
    relocate, or the candidate's city is within the request's radius,
  - education and experience: only when the request sets them, as minimums; a candidate without the data fails them.
- Matching runs when a request is published and whenever a candidate's profile changes, against open requests. No
  limits on the number of matches. One match per (request, candidate), so nobody is notified twice.
- Match lifecycle (double opt-in): the candidate is notified of the employer's interest and may answer; only then the
  recruiter sees the candidate's data and confirms; then the recruiter's calendar (Microsoft 365 through Microsoft Graph;
  Google later) proposes meeting dates the recruiter approves, and the candidate picks one.
- Notifications are in-app (bell with unread count) and by e-mail, collected into one message per few minutes; users
  confirm their e-mail address in Keycloak before they can log in.

## Stack
- Java 21, Spring Boot 3.5.x, Maven (wrapper: `./mvnw`)
- PostgreSQL 15, Flyway (schema migrations)
- RabbitMQ (asynchronous messaging), Keycloak 26.8 (OAuth2/JWT)
- JUnit 5, Testcontainers

## Architecture: modular monolith
Single deployable artifact (`cm-app`), split into Maven modules by domain:

| Module | Responsibility |
|---|---|
| `cm-app` | Entry point, security configuration, `application.yaml` |
| `cm-shared` | Shared infrastructure: messaging (outbox, `IdempotentConsumer`, retention), Keycloak config, business `Clock` |
| `cm-auth` | Registration and users (Keycloak Admin API) |
| `cm-candidate` | Candidate profile |
| `cm-catalog` | Catalogs (skills, cities, fields of study) and their suggestions |
| `cm-employer` | Employer profile (company data of a recruiter) |
| `cm-hiring` | Hiring requests: drafts, publication for 60 days, closing |
| `cm-matching` | Matching candidates with open hiring requests from their events; match lifecycle (double opt-in) |
| `cm-notification` | In-app notifications created from match and meeting events |
| `cm-meeting` | Meeting dates for confirmed matches: proposal, candidate's choice, scheduling in the recruiter's calendar |
| `cm-integration` | External services: AI skill normalization (Claude), recruiter's calendar (Microsoft Graph) |

`cm-integration` implements ports from `com.candidate_manager.shared.integration` and depends only on `cm-shared`.

Rules:
- No splitting into microservices. Module boundaries are package and Maven dependency boundaries.
- Domain modules depend only on `cm-shared`, not on each other. Cross-module communication
  goes through events or narrow interfaces in `com.candidate_manager.shared.directory`, implemented by the owning module.
- Package layout within a module: `web` / `application` / `domain` / `infrastructure`
  (as in `cm-auth`).
- Domain-specific code (event listeners, handlers) belongs in its domain module, not in `cm-shared`.

## Running locally
```bash
docker compose up -d                 # Postgres :5433, Keycloak :8081, RabbitMQ :5672/:15672, Mailpit :1025/:8025
./mvnw -pl cm-app -am spring-boot:run   # runs with the `local` profile
./mvnw -DskipTests package           # executable jar: cm-app/target/cm-app-<version>.jar
./mvnw test                          # requires running Docker (Testcontainers)
./mvnw -pl <module> -am test         # tests for a single module
```
The jar runs without the `local` profile and needs the environment variables listed in `docs/production.md`.

## Beta environment
One-server hosted test environment (not production): `deploy/beta` (Dockerfile at the root, compose with Caddy,
Keycloak in `start` mode, beta realm template, `deploy.sh` and `backup.sh` over SSH), described in `docs/beta.md`.

## Rules (`.claude/rules`)
Always loaded:
- `workflow.md`: plan first, show the diff, never commit, report real test results.
- `code-style.md`: English, no comments, meaningful names (also in the API), simplicity, business clock.
- `transactions-and-concurrency.md`: transaction boundaries, explicit conflict resolution, idempotent consumers, outbox.

Loaded when working on matching files (`paths` in each file):
- `database.md`: Flyway migrations and database constraints.
- `testing.md`: Testcontainers integration and concurrency tests.
- `messaging.md`: outbox, consumers, RabbitMQ naming and topology, event contracts, retention.
- `security-and-api.md`: roles, tokens, registration, realm hardening, `ProblemDetail` errors.
- `local-environment.md`: Keycloak realm import, local secret, SQL logging, curl login.
- `candidates.md`: `cm-candidate` profile, name ownership, lost update detection.
- `catalog.md`: `cm-catalog` sources and their import, search normalization, ranking and performance guards.
- `employers.md`: `cm-employer` profile created from registration, completeness needed for publishing.
- `hiring-requests.md`: `cm-hiring` lifecycle, publishing rules, derived expiration, ownership.
- `matching.md`: `cm-matching` copies fed by events, the matching query, ordering, the matching lock, lifecycle and privacy.
- `email-notifications.md`: e-mail delivery queue, collecting, recipients from Keycloak, templates, Mailpit.
- `notifications.md`: `cm-notification` sources, stored data and API.
- `meetings.md`: `cm-meeting` lifecycle and scheduling, the Microsoft calendar connection and its tokens.
- `skill-normalization.md`: AI normalization of custom skills, claiming, merge events and the evaluation test.
- `frontend-contract.md`: browser login with PKCE, CORS, OpenAPI description and its committed snapshot.

A new domain module gets its own rule file scoped to its paths.

## Known technical debt
- E-mail notifications are at least once: a crash right after sending can send a message twice.
- Keycloak realm in the repo is for local development only; the production realm is configured by hand following the
  checklist in `docs/production.md`.
- Outbox: a row that always fails to send (e.g. missing exchange) blocks the rows behind it; deliberate
  fail-loud choice. Alternative if needed: `attempts` + `next_attempt_at` columns with backoff.
- Outbox: one publisher confirm per message; if throughput becomes a problem, measure first, then consider
  more relay instances, batched confirms or correlated confirms.
- Meetings: no Google Calendar yet, no Polish public holidays in free dates (busy only if the recruiter's calendar says
  so). A calendar event whose cancellation was abandoned (calendar disconnected or failing) stays in the calendar.
