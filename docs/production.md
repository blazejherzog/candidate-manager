# Production checklist

The executable jar (`cm-app/target/cm-app-<version>.jar`) runs without a profile and reads its environment-specific
settings from environment variables. Local values live only in `application-local.yaml` (the `local` profile used by
`spring-boot:run`). The application refuses to start when a required value is missing (an empty `DATABASE_URL` is
reported by Spring itself, the other values by the application), and outside the `local` profile when
`KEYCLOAK_CLIENT_SECRET` is the local secret or `app.cors.allowed-origins` contains `*` or an origin on a local host
(`localhost`, `127.0.0.0/8`, `::1`, `0.0.0.0`, any scheme or port).

- [ ] Never activate the `local` profile in production (`SPRING_PROFILES_ACTIVE` must not contain `local`).
- [ ] Never set `app.local-settings-guard.enabled` (`APP_LOCALSETTINGSGUARD_ENABLED`) in production: the switch exists only
  for the tests, which use the local realm file.

## Environment variables

Required:

| Variable | Purpose |
|---|---|
| `DATABASE_URL` | JDBC URL of the PostgreSQL 15 database, e.g. `jdbc:postgresql://db:5432/candidate_manager` |
| `DATABASE_USERNAME`, `DATABASE_PASSWORD` | Database user of the application (see "Database") |
| `RABBITMQ_HOST` | RabbitMQ host |
| `RABBITMQ_USERNAME`, `RABBITMQ_PASSWORD` | Dedicated RabbitMQ user (see "RabbitMQ") |
| `KEYCLOAK_ISSUER_URI` | Issuer of access tokens, `https://<keycloak-host>/realms/<realm>`; must equal the `iss` claim exactly |
| `KEYCLOAK_SERVER_URL` | Base URL of Keycloak for the Admin API and the OpenAPI login URLs, `https://<keycloak-host>` |
| `KEYCLOAK_REALM` | Realm name, e.g. `cm-realm` (the same realm as in `KEYCLOAK_ISSUER_URI`) |
| `KEYCLOAK_CLIENT_SECRET` | Secret of the `cm-backend` client of the production realm, from a secret manager |
| `SMTP_HOST`, `SMTP_PORT` | SMTP server for e-mail notifications |
| `EMAIL_FROM` | Sender address of e-mail notifications |
| `FRONTEND_URL` | Public URL of the frontend without a trailing slash, e.g. `https://app.example.com`; e-mail links append `/matches/{id}`, `/settings/email` and `/recruiter/company` to it |

Optional:

| Variable | Purpose |
|---|---|
| `RABBITMQ_PORT` | AMQP port, default `5672`; set `5671` with TLS |
| `RABBITMQ_VIRTUAL_HOST` | RabbitMQ vhost of the application, default `/` |
| `RABBITMQ_SSL_ENABLED` | `true` for TLS to the broker (with `RABBITMQ_PORT=5671`), default `false` |
| `SMTP_USERNAME`, `SMTP_PASSWORD` | SMTP authentication, when the server requires it |
| `TRUSTED_PROXIES` | Regular expression of the reverse proxy or load balancer addresses whose `X-Forwarded-For` is trusted (see "Reverse proxy"); empty: the header is ignored |
| `APP_CORS_ALLOWED_ORIGINS` | Comma-separated public origins of the frontend when it is served from another origin; empty: same-origin deployment |
| `MICROSOFT_CLIENT_ID`, `MICROSOFT_CLIENT_SECRET` | Entra ID app registration for the recruiter's Microsoft 365 calendar |
| `MICROSOFT_TOKEN_ENCRYPTION_KEY` | AES-256 key (32 bytes, Base64, `openssl rand -base64 32`) encrypting stored refresh tokens; never rotate it without reconnecting calendars |
| `MICROSOFT_REDIRECT_URI` | `<FRONTEND_URL>/calendar/callback`, registered in the Entra app as a "Web" redirect URI |
| `OPERATIONS_ALERT_EMAIL` | Address that receives operations alerts (see "Operations alerts"); empty: alerts are only logged at ERROR |
| `ANTHROPIC_API_KEY` | Claude API key for AI normalization of custom skills; without it custom skills stay pending |

Without all four `MICROSOFT_*` values the calendar is `NOT_CONFIGURED` and meetings work in the app only.

## Keycloak realm

Configure the production realm in the Keycloak admin console. Do not import `docker-init-keycloak/cm-realm-realm.json`:
it contains a fixed client secret, a local administrator with a known password, local redirect URIs and the password
grant. Recreate these settings from it:

- [ ] Hostname and HTTPS: Keycloak runs in production mode (`start`, not `start-dev`) with `KC_HOSTNAME` set to its
  public URL behind TLS; realm "Require SSL" is at least `external requests`.
- [ ] Realm login settings: user registration off (users register through the API), login with e-mail on, duplicate
  e-mails off, password policy at least `length(8)`.
- [ ] Realm name shown to users (Realm settings, General): "Display name" `Candidate Manager`.
- [ ] Language (Realm settings, Localization): internationalization on, `pl` as the only supported locale and the
  default locale, so the login pages and Keycloak's e-mails are Polish whatever the browser language (the
  application is Polish only).
- [ ] Realm roles `CANDIDATE`, `RECRUITER` and `ADMIN`.
- [ ] Tokens: "Revoke refresh token" on with maximum reuse `0`.
- [ ] Brute force detection on: lockout temporary (not permanent), 5 failures, wait increment 60 s, maximum wait 15 min,
  failure reset time 12 h, quick login check 1000 ms, minimum quick login wait 60 s.
- [ ] `verifyEmail` on, and realm SMTP (Realm settings, Email) configured with a real sender and server; without it
  nobody can confirm the address and log in.
- [ ] Declarative user profile (Realm settings, User profile), as in the local realm:
  - `email`, `firstName`, `lastName` required for users, viewable by `admin` and `user`, editable by `admin` only;
  - `username` editable by `admin` and `user`, with the validations length 3-255, `username-prohibited-characters`
    and `up-username-not-idn-homograph`;
  - attribute `registrationId` (length at most 36), viewable and editable by `admin` only. Without it Keycloak drops
    the attribute silently and incomplete registrations cannot be cleaned up.
- [ ] Client `cm-backend`: confidential (client authentication on), standard flow, direct access grants and implicit
  flow off, service account on; default client scopes include `kc-admin-api` (required by Keycloak 26.8 for the Admin
  API) next to `basic`, `roles`, `profile`, `email`, `web-origins`, `acr`.
- [ ] Service account of `cm-backend`: client roles `manage-users`, `view-users` and `view-realm` of `realm-management`.
- [ ] Own `cm-backend` secret, generated by Keycloak, stored only in the secret manager as `KEYCLOAK_CLIENT_SECRET`.
  Rotation: regenerate the secret (or use Keycloak's client secret rotation policy to keep the old one valid for a
  while), update the secret manager, restart the application.
- [ ] Client `cm-web`: public, standard flow on, PKCE method `S256`, direct access grants off, implicit flow off.
  Exact redirect URIs, no wildcards: the frontend's login callback URL(s) (e.g. `https://app.example.com/callback`).
  Post-logout redirect URIs: the exact frontend URL(s). Web origins: the exact frontend origin(s), no `*`. No Swagger UI
  redirect, because Swagger is disabled in production.
- [ ] Protocol mapper `cm-backend-audience` on `cm-web` (Client scopes, `cm-web-dedicated`, "By configuration",
  Audience): mapper type `oidc-audience-mapper`, included client audience `cm-backend`, "Add to access token" on,
  "Add to ID token" off. Without it every API call answers 401, because the API accepts only tokens with
  `aud: cm-backend`.
- [ ] Administrators: create users in the admin console with the realm role `ADMIN` (never through registration), with
  a confirmed e-mail and a strong password; consider OTP for them.
- [ ] No local administrator `cm-admin`.

## Reverse proxy

- [ ] TLS terminates at a reverse proxy or load balancer in front of the application and Keycloak.
- [ ] The proxy overwrites `X-Forwarded-For` with the client address (and sets `X-Forwarded-Proto`) instead of
  appending to what the client sent; registration rate limits count per client address.
- [ ] `TRUSTED_PROXIES` matches exactly the proxy addresses (public ones too), e.g. `10\.0\.0\.5`. Only requests from
  them have `X-Forwarded-For` applied.
- [ ] `/actuator/**` other than health is denied by the application anyway; the proxy may additionally keep
  `/actuator` internal.

## RabbitMQ

- [ ] A dedicated user (not `guest`, which RabbitMQ also limits to localhost) with a strong password, in its own
  vhost (`RABBITMQ_VIRTUAL_HOST`) if the broker is shared, with configure, write and read permissions on that vhost: the application declares its
  exchanges and queues (`cm.*`, `cm-*`, `cm.dlx`, `cm.unroutable`) itself on the first connection.
- [ ] TLS between the application and the broker when they do not share a private network: `RABBITMQ_SSL_ENABLED=true`
  and `RABBITMQ_PORT=5671`.
- [ ] Watch the broker's health through the operations alerts (below), because readiness does not include it: while
  the broker is down, events wait in the outbox and are sent when it is back, and the outbox alert fires after 5 minutes.

## Operations alerts

Every minute the application checks the dead-letter queues (`<queue>.dlq`), `cm.unroutable.queue` and the outbox.

- [ ] Set `OPERATIONS_ALERT_EMAIL` to a monitored mailbox (a team address, not a person) and make sure the SMTP server
  accepts mail to it; the sender is `EMAIL_FROM`. Each alert also appears in the log at ERROR, so log-based alerting
  works without it.
- [ ] Meaning of an alert (each kind is sent at most once per hour while the condition lasts, across all instances):
  - dead-letter queue not empty: a consumer failed a message three times. Find the cause in the log, fix it, then use
    "Kolejki błędów" in the admin panel to send the messages back to processing; duplicates are ignored by consumers.
  - unroutable messages: an event was published with a routing key no queue is bound to, usually a missing entry in
    `rabbitmq.queues`. The application cannot redeliver them; inspect them in the RabbitMQ management UI.
  - outbox: the oldest event not yet sent to RabbitMQ is older than 5 minutes. The broker is unreachable or one row
    cannot be sent and blocks the rest; check the broker and the `OutboxRelay` log.
- [ ] The Micrometer gauges `messaging.dead.letter.messages`, `messaging.unroutable.messages` and
  `messaging.outbox.oldest.pending.age` exist for a future metrics exporter; Actuator does not expose them.

## Database

- [ ] PostgreSQL 15, a dedicated database and a dedicated user owning its schema: Flyway applies the migrations at
  startup, so the user needs to create and alter tables in it. No superuser.
- [ ] Backups and point-in-time recovery for the database.

## Probes and endpoints

- [ ] Liveness: `GET /actuator/health/liveness` (application state only).
- [ ] Readiness: `GET /actuator/health/readiness` (readiness state and database). It answers 503 while the database is
  unavailable. RabbitMQ is deliberately not included: the outbox keeps events until the broker is back, so a broker
  outage must not take every instance out of the load balancer.
- [ ] Both answer without a token and show only the status, never component details. All other actuator endpoints are
  not exposed and denied.
- [ ] Swagger UI and `/v3/api-docs` are disabled by default (springdoc is enabled only in the `local` profile); the
  contract for the frontend is the committed `docs/openapi.json`.
