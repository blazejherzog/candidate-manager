---
paths:
  - "docker-compose.yaml"
  - "docker-init-keycloak/**"
  - "deploy/beta/**"
  - "**/src/main/resources/application*.yaml"
  - "**/pom.xml"
---

# Local environment

- `application.yaml` holds no local values: connections, Keycloak, SMTP, the e-mail sender, the frontend URL and the
  Microsoft redirect URI come from environment variables (`docs/production.md`). `application-local.yaml` sets the local
  values for docker compose: datasource (`localhost:5433`, `cmanager`), RabbitMQ (`localhost:5672`, `guest`), the JWT
  issuer and Keycloak URL and realm (`localhost:8081`, `cm-realm`), the `cm-backend` secret, Mailpit SMTP
  (`localhost:1025`), the e-mail sender, `http://localhost:5173` as frontend URL and CORS origin, the Microsoft redirect URI,
  Swagger and the relaxed registration limit.
- Missing required values stop the start: `@NotBlank` on `KeycloakProperties`, `EmailNotificationProperties` and
  `JwtIssuerProperties`, and `RequiredConnectionSettingsCheck` for Spring's datasource credentials, RabbitMQ and SMTP
  (an empty datasource URL already fails in Spring). Keep the empty defaults (`${X:}`) so the check sees an empty value.
- Outside the `local` profile `LocalSettingsGuard` refuses the local `cm-backend` secret and the CORS origin `*` or any
  origin whose host (parsed, case-insensitive, any scheme and port) is `localhost`, `::1`, `0.0.0.0` or in `127.0.0.0/8`;
  values that are not valid URIs count as non-local. Tests disable it (`app.local-settings-guard.enabled: false`),
  because they use the realm file and the local frontend origin; production never sets the switch or the `local`
  profile.
- SQL logging is off by default; enable it locally with `--logging.level.org.hibernate.SQL=debug`.
- `cm-realm` is imported from `docker-init-keycloak/cm-realm-realm.json` on Keycloak's first start
  (the file name must be `<realm>-realm.json`). An existing realm is never overwritten: after changing
  the file, delete the realm in the admin console or remove the `keycloak_pgdata` volume.
  Without the current realm the `registrationId` attribute is dropped silently and incomplete registrations cannot
  be cleaned up.
- The realm has the display name "Candidate Manager" and Polish as the only supported and the default locale, so the
  login pages and Keycloak's e-mails are Polish whatever the browser language (the application is Polish only). A
  realm imported before that keeps English pages: in the admin console (http://localhost:8081, realm `cm-realm`) set
  Realm settings, General, "Display name", and Realm settings, Localization, "Internationalization" on with `pl` as
  the only supported and the default locale; or remove the `keycloak_pgdata` volume (this deletes local users).
- The beta realm template `deploy/beta/keycloak/cm-realm-realm.json` is derived from this file: it differs only in
  environment placeholders (`${REALM_...}`: `cm-backend` secret, frontend URLs, SMTP, initial administrator), exact
  redirect URIs and no direct access grants on `cm-web`. Change both files together. Keycloak substitutes only
  placeholders whose environment variable exists, so message keys such as `${username}` in the user profile stay.
- The `cm-backend` client secret is fixed for local development only: the realm file sets it and
  `application-local.yaml` repeats it. It protects nothing beyond the local Keycloak, whose admin login is in
  `docker-compose.yaml` anyway. `spring-boot:run` activates the `local` profile (`cm-app/pom.xml`);
  the jar does not.
- Outside local development the secret comes from `KEYCLOAK_CLIENT_SECRET`, supplied by the environment
  (secret manager); the realm there is not imported from this file. Without it the application does not start.
  Keep the empty default in `${KEYCLOAK_CLIENT_SECRET:}`: an unresolved placeholder would be bound as literal
  text and pass `@NotBlank`, so a missing secret would only show up as 502 on the first registration.
- The realm file also creates the local administrator `cm-admin` (password `Admin-local-dev-1`, local only, like the
  client secret). An existing local realm does not get the `ADMIN` role and user from a changed file: delete the realm
  or the `keycloak_pgdata` volume once. Production administrators are created in the Keycloak admin console.
- Swagger UI: http://localhost:8080/swagger-ui.html ("Authorize" logs in through `cm-web` with PKCE). The frontend dev
  server is expected on http://localhost:5173.
- The realm requires a confirmed e-mail address (`verifyEmail`): Keycloak sends the link through Mailpit
  (http://localhost:8025) on the first login, also for the password grant below, which answers "Account is not fully
  set up" until the link is opened. Test helpers in `KeycloakTestContainer` confirm the address before logging in.
- Register and log in (local only; `cm-web` allows the password grant for curl):
  ```bash
  curl -X POST localhost:8080/api/auth/register/candidate -H 'Content-Type: application/json' \
    -d '{"username":"anna","email":"anna@example.com","password":"Secret-pass-1","firstName":"Anna","lastName":"Nowak"}'
  curl -d grant_type=password -d client_id=cm-web -d username=anna -d password=Secret-pass-1 \
    localhost:8081/realms/cm-realm/protocol/openid-connect/token
  ```
