# Beta environment

The beta is the cheapest hosted test environment: the whole application on one Linux server, reachable from a
browser over HTTPS. It is not production (see "What the beta deliberately lacks"). Target: Oracle Cloud Always Free,
Ampere A1 (ARM64) Ubuntu, 2 OCPU / 12 GB; fallback: Hetzner Cloud x86 with 4 GB.

Everything lives in `deploy/beta`:

| File | Purpose |
|---|---|
| `compose.yaml` | Caddy, the application, Keycloak 26.8.2 (`start`), PostgreSQL 15, RabbitMQ 3 and Mailpit on one network (`10.250.0.0/24`); only Caddy publishes ports 80 and 443 |
| `Caddyfile` | TLS, security headers and routing of the three hosts |
| `keycloak/cm-realm-realm.json` | Beta realm template, imported on Keycloak's first start with values from the environment |
| `postgres/create-databases.sh` | Creates the databases and users `candidate_manager` and `keycloak` on the first start of PostgreSQL |
| `rabbitmq/rabbitmq.conf` | Memory limit of the broker matching its container limit |
| `beta.env.example` | Variables of the server env file, placeholders only |
| `deploy.sh`, `backup.sh`, `remote-settings.sh` | Deployment and database backups, run from the Mac over SSH |
| `compose.local-test.yaml` | Local test only: makes the application trust Caddy's internal certificate authority |

## How it fits together

- Three hosts, by default `sslip.io` names of the server IP (`app.<IP>.sslip.io` resolves to `<IP>`), so no domain
  is needed. A real domain later is only a change of the env file (see "Switching to a real domain").
- `APP_HOST` serves the frontend (built into the Caddy image from `../candidate-manager-web`, see its `Dockerfile`)
  and proxies `/api/*` and `/actuator/health/readiness` to the application. The frontend calls the API on its own
  origin (`VITE_API_BASE_URL` is empty), so CORS stays empty.
- `AUTH_HOST` proxies Keycloak. Keycloak runs in production mode with `KC_HOSTNAME=https://<AUTH_HOST>`, plain HTTP
  only inside the compose network and `KC_PROXY_HEADERS=xforwarded`; Caddy overwrites `X-Forwarded-For`, `-Proto` and
  `-Host` (it trusts no upstream proxy).
- `MAIL_HOST` shows the Mailpit UI behind basic auth. Mailpit catches every e-mail of the application and of Keycloak
  (account confirmation links); nothing reaches real inboxes until SMTP is switched to Brevo.
- The application validates tokens against the public issuer `https://<AUTH_HOST>/realms/cm-realm`. The application
  container resolves `AUTH_HOST` to Caddy's fixed address (`extra_hosts`), so discovery and keys go through Caddy with
  the public name and a valid certificate, without leaving the server (no hairpin NAT needed). The Admin API is called
  internally on `http://keycloak:8080`.
- `TRUSTED_PROXIES` is Caddy's fixed address `10.250.0.10`, so registration rate limits count real client addresses.
- Containers restart unless stopped; data lives in named volumes (`cm-beta_postgres_data`, `cm-beta_rabbitmq_data`,
  `cm-beta_mailpit_data`, `cm-beta_caddy_data` with certificates).
- Memory limits: application 1280 MB, Keycloak 1200 MB, PostgreSQL 512 MB, RabbitMQ 512 MB, Caddy and Mailpit 128 MB
  each, about 3.7 GB in total: comfortable on 12 GB and still possible on 4 GB with swap.

## 1. Oracle Cloud account and VM

1. Sign up for Oracle Cloud Free Tier (a payment card is needed for verification; Always Free resources cost
   nothing). The home region cannot be changed later: choose **Germany Central (Frankfurt)**.
2. Compute, Instances, Create instance:
   - Image: Canonical Ubuntu 24.04 (the aarch64 build is picked automatically for the Ampere shape).
   - Shape: Ampere, `VM.Standard.A1.Flex`, 2 OCPU, 12 GB memory (within the Always Free limit of 4 OCPU / 24 GB).
   - Networking: create a new VCN with a public subnet and assign a public IPv4 address.
   - SSH key: paste the public key from step 2.
   - Boot volume: the default 50 GB is enough.
3. "Out of capacity for shape VM.Standard.A1.Flex" is common in Frankfurt. Try another availability domain, try again
   at another time of day (early morning works more often), or upgrade the account to Pay As You Go: Always Free
   resources stay free, capacity is easier to get and idle Always Free instances are not reclaimed. Set a budget alert
   of a few euros if you upgrade.
4. Note the public IP address: below it is `<IP>`.

## 2. SSH key

On the Mac:
```bash
ssh-keygen -t ed25519 -f ~/.ssh/candidate-manager-beta -C candidate-manager-beta
cat ~/.ssh/candidate-manager-beta.pub
ssh -i ~/.ssh/candidate-manager-beta ubuntu@<IP>
```

## 3. Open ports 80 and 443

Both layers must allow the traffic.

1. VCN security list: Networking, Virtual cloud networks, your VCN, Security, the default security list, Add ingress
   rules: source `0.0.0.0/0`, TCP, destination port `80`; the same for `443`; optionally UDP `443` (HTTP/3).
2. iptables on the VM: Oracle's Ubuntu images reject everything except SSH. Do this before installing Docker, so the
   saved rules do not contain Docker's chains:
   ```bash
   sudo iptables -I INPUT -p tcp -m multiport --dports 80,443 -m conntrack --ctstate NEW -j ACCEPT
   sudo iptables -I INPUT -p udp --dport 443 -m conntrack --ctstate NEW -j ACCEPT
   sudo netfilter-persistent save
   ```

## 4. Docker with the compose plugin

On the VM:
```bash
curl -fsSL https://get.docker.com -o get-docker.sh
sudo sh get-docker.sh
sudo usermod -aG docker "$USER"
exit
```
Log in again, then check `docker compose version`. The script installs the engine, the compose and buildx plugins for
arm64 or amd64.

## 5. Env file

The env file lives only on the server (`~/beta.env`, mode 600) and never in a repository. Copy the example and fill it
in:
```bash
scp -i ~/.ssh/candidate-manager-beta deploy/beta/beta.env.example ubuntu@<IP>:beta.env
ssh -i ~/.ssh/candidate-manager-beta ubuntu@<IP> 'chmod 600 beta.env'
```

| Variable | Value |
|---|---|
| `APP_HOST`, `AUTH_HOST`, `MAIL_HOST` | `app.<IP>.sslip.io`, `auth.<IP>.sslip.io`, `mail.<IP>.sslip.io` |
| `CADDY_TLS` | Your e-mail address for Let's Encrypt; `internal` only for the local test |
| `MAIL_UI_USERNAME` | Login of the Mailpit UI, e.g. `beta` |
| `MAIL_UI_PASSWORD_HASH` | bcrypt hash of the Mailpit UI password, in single quotes (it contains `$`) |
| `POSTGRES_SUPERUSER_PASSWORD` | Password of the PostgreSQL superuser `postgres` |
| `APP_DB_PASSWORD`, `KEYCLOAK_DB_PASSWORD` | Passwords of the database users `candidate_manager` and `keycloak` |
| `RABBITMQ_PASSWORD` | Password of the RabbitMQ user `candidate_manager` |
| `KEYCLOAK_ADMIN_USERNAME`, `KEYCLOAK_ADMIN_PASSWORD` | Bootstrap administrator of the Keycloak admin console (realm `master`) |
| `KEYCLOAK_CLIENT_SECRET` | Secret of the `cm-backend` client, written into the realm on import and used by the application |
| `REALM_ADMIN_USERNAME`, `REALM_ADMIN_EMAIL`, `REALM_ADMIN_PASSWORD` | Application administrator (role `ADMIN`, confirmed e-mail) created on import |
| `EMAIL_FROM` | Sender of the application's and Keycloak's e-mails |
| `SMTP_HOST`, `SMTP_PORT`, `SMTP_AUTH`, `SMTP_STARTTLS`, `SMTP_USERNAME`, `SMTP_PASSWORD` | SMTP server; Mailpit by default (`mailpit`, `1025`, no auth) |
| `OPERATIONS_ALERT_EMAIL`, `ANTHROPIC_API_KEY`, `MICROSOFT_*` | Optional, as in `docs/production.md` |

Generate the secrets with `openssl rand -hex 24` (passwords) and `openssl rand -hex 32` (`KEYCLOAK_CLIENT_SECRET`);
hex values need no quoting. Choose the Mailpit password, keep it in your password manager and hash it on the server:
```bash
docker run --rm caddy:2.11 caddy hash-password --plaintext '<mailpit password>'
```
`REALM_ADMIN_PASSWORD` must satisfy the realm password policy (at least 8 characters).

The `KEYCLOAK_*` admin, `REALM_*` and SMTP values are written into Keycloak only when the realm is imported, i.e. on
the very first start. Changing them later in the env file changes the application side only; change the realm in the
Keycloak admin console (see the sections below).

## 6. First deploy

From the backend repository on the Mac (the frontend repository must be next to it, `../candidate-manager-web`, or set
`BETA_FRONTEND_DIR`):
```bash
BETA_SSH_HOST=<IP> BETA_SSH_KEY=~/.ssh/candidate-manager-beta deploy/beta/deploy.sh
```
Optional: `BETA_SSH_USER` (default `ubuntu`), `BETA_REMOTE_DIR` (default `candidate-manager-beta` in the user's home),
`BETA_REMOTE_ENV_FILE` (default `beta.env` in the user's home), `BETA_READINESS_TIMEOUT_SECONDS` (default 900).

The script copies both repositories to the server (without `target`, `node_modules`, `.git`, `dist`), runs
`docker compose ... up -d --build` there and waits until `https://<APP_HOST>/actuator/health/readiness` answers through
Caddy. The first run builds both images on the server and takes several minutes; later runs reuse the Maven and npm
caches. Run it again after every change: it is idempotent.

Useful commands on the server:
```bash
alias beta='docker compose -f ~/candidate-manager-beta/candidate-manager/deploy/beta/compose.yaml --env-file ~/beta.env'
beta ps
beta logs -f app
beta restart app
```

## 7. Mailpit and the administrator

- Mailpit: `https://<MAIL_HOST>`, login `MAIL_UI_USERNAME` with the password you hashed. To change it, hash a new
  password, replace `MAIL_UI_PASSWORD_HASH` and run `deploy.sh` again.
- Application administrator: open `https://<APP_HOST>`, "Zaloguj się", log in as `REALM_ADMIN_USERNAME` with
  `REALM_ADMIN_PASSWORD`. Its e-mail is already confirmed.
- Testers register in the application. Keycloak sends the confirmation link on their first login; with Mailpit it
  appears in the Mailpit UI, from where you forward it (or give testers the Mailpit login).
- Keycloak admin console: `https://<AUTH_HOST>/admin`, `KEYCLOAK_ADMIN_USERNAME` / `KEYCLOAK_ADMIN_PASSWORD`. Keycloak
  marks this bootstrap account as temporary: create a permanent administrator in the `master` realm and delete the
  bootstrap one.

## 8. Hetzner fallback

When Oracle has no capacity: Hetzner Cloud, a shared x86 server with 4 GB (e.g. CX22), Ubuntu 24.04, location
Falkenstein or Nuremberg, with your SSH key. Differences:
- Firewall: Hetzner images do not block ports; if you attach a Hetzner Cloud Firewall, allow TCP 22, 80, 443 (and
  UDP 443). Skip the iptables step.
- The user is `root`: `BETA_SSH_USER=root`.
- Add swap, because the memory limits total about 3.7 GB:
  ```bash
  fallocate -l 2G /swapfile && chmod 600 /swapfile && mkswap /swapfile && swapon /swapfile
  echo '/swapfile none swap sw 0 0' >> /etc/fstab
  ```
The images build natively on amd64 as well; everything else is the same.

## 9. Switching Mailpit to Brevo

1. Create a Brevo account, verify the sender (a single sender address or, better, your domain) and create an SMTP key
   (SMTP & API, SMTP). The free plan sends 300 e-mails a day.
2. In `~/beta.env`: `SMTP_HOST=smtp-relay.brevo.com`, `SMTP_PORT=587`, `SMTP_AUTH=true`, `SMTP_STARTTLS=true`,
   `SMTP_USERNAME=<Brevo SMTP login>`, `SMTP_PASSWORD=<SMTP key>`, `EMAIL_FROM=<verified sender>`; run `deploy.sh`.
   This switches the application.
3. Keycloak keeps the SMTP settings imported with the realm: in the admin console, realm `cm-realm`, Realm settings,
   Email, set the same host, port, sender, "Enable StartTLS", "Enable authentication" with the login and key, and use
   "Test connection".
4. Mailpit stays available for older messages; it no longer receives new ones.

## 10. Switching to a real domain

1. Create DNS `A` records for the three names (e.g. `app.example.com`, `auth.example.com`, `mail.example.com`)
   pointing to `<IP>`.
2. Change `APP_HOST`, `AUTH_HOST`, `MAIL_HOST` (and `CADDY_TLS` if needed) in `~/beta.env` and run `deploy.sh`. The
   frontend image is rebuilt with the new Keycloak address, Caddy obtains new certificates, the application validates
   the new issuer.
3. The realm keeps the URLs from its import: in the admin console, client `cm-web`, set "Valid redirect URIs" to
   `https://<APP_HOST>/auth/callback`, "Valid post logout redirect URIs" to `https://<APP_HOST>/` and "Web origins" to
   `https://<APP_HOST>`. Tokens issued under the old issuer stop working, so everybody logs in again.
4. With a Microsoft calendar connection, register `https://<APP_HOST>/calendar/callback` in the Entra app.

## 11. Backups

```bash
BETA_SSH_HOST=<IP> BETA_SSH_KEY=~/.ssh/candidate-manager-beta deploy/beta/backup.sh
```
It writes `pg_dump` custom-format dumps of `candidate_manager` and `keycloak` to `~/beta-backups` on the server and
copies them to `~/candidate-manager-beta-backups` on the Mac (`BETA_LOCAL_BACKUP_DIR`). Both databases belong together:
restore them from the same run. Restore on the server, with the application and Keycloak stopped:
```bash
beta stop app keycloak
beta exec -T postgres pg_restore --username postgres --clean --if-exists --dbname candidate_manager < beta-backups/<file>-candidate_manager.dump
beta exec -T postgres pg_restore --username postgres --clean --if-exists --dbname keycloak < beta-backups/<file>-keycloak.dump
beta start keycloak app
```
Old dumps are not deleted automatically.

## 12. Local test of the beta stack

The stack runs on a Mac with Docker Desktop, with Caddy's internal certificate authority instead of Let's Encrypt.
Ports 80 and 443 must be free; nothing else is published, so the local development compose can run at the same time.

1. Create an env file outside the repository from `beta.env.example` with `APP_HOST=app.127.0.0.1.sslip.io`,
   `AUTH_HOST=auth.127.0.0.1.sslip.io`, `MAIL_HOST=mail.127.0.0.1.sslip.io` and `CADDY_TLS=internal`.
2. Start it with the local-test override, which waits for Caddy's root certificate, adds it to a copy of the JVM's
   trust store and points the application at it (the server never uses this file: Let's Encrypt certificates are
   trusted as they are):
   ```bash
   docker compose -f deploy/beta/compose.yaml -f deploy/beta/compose.local-test.yaml --env-file <env file> up -d --build
   ```
3. For the browser, trust Caddy's root certificate once (or accept the warning on all three hosts, starting with
   `AUTH_HOST`, because the frontend calls Keycloak from scripts):
   ```bash
   docker compose -f deploy/beta/compose.yaml --env-file <env file> cp caddy:/data/caddy/pki/authorities/local/root.crt caddy-local-root.crt
   sudo security add-trusted-cert -d -r trustRoot -k /Library/Keychains/System.keychain caddy-local-root.crt
   ```
4. Stop it with `down` (the same files); `down -v` also deletes the data, the realm and the certificate authority.

## What the beta deliberately lacks

- Real users and GDPR: no privacy policy, no processing agreements, no data retention rules, e-mails readable in
  Mailpit by whoever has its password. Use test data and invited testers only.
- Monitoring: only Docker healthchecks and automatic restarts; operations alerts go to Mailpit unless
  `OPERATIONS_ALERT_EMAIL` and real SMTP are set; no metrics, no log shipping, no uptime checks.
- CI: images are built on the server from the working copy on your Mac; no pipeline, no image registry, no tests
  before a deploy.
- Resilience: one server, no high availability, manual backups without encryption or off-site rotation, public
  Keycloak admin console.
