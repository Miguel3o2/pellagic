# Production Readiness Audit

**Date:** 2026-11-05  
**Commit:** `a7ba752` (launch-hardening pass; follows `97dee2c`)  
**Verdict:** The application is structurally ready to deploy. The remaining
launch blockers are external accounts, credentials, and legal review — not
application code.

> Internal document. Do not publish.

> **2026-11-11 update:** A Day 10 pass added database readiness
> (`/api/health/ready`), a read-only deployment smoke test, a backup/restore
> drill, and keyed-board preflight checks. Section 8 has the current gate.

---

## 1. What passed in this pass

| Check | Command | Result |
| --- | --- | --- |
| Frontend production build | `npm run build` | Pass |
| Tool tests | `npm run test:tools` | 25 pass |
| Secret scan | `npm run check:secrets` | No credentials in the tree |
| Dependency scan | `npm run check:dependencies` | No unallowed advisories |
| Backend tests | `.\mvnw.cmd test` | 355 pass |
| Docker image build | `docker build -t pelagic:ci .` | Pass, no warnings |
| Guard refuses an unsafe image | `docker run --rm pelagic:ci` | Refuses with the JWT, mail, and H2 blockers |
| PostgreSQL boot + health | container on the Compose network | Pass: guard passed, 14 tables, `/api/health` ok, `/` 200, healthcheck healthy |

The PostgreSQL run is the important one: the H2 tests cannot catch a migration
that only works on H2. The image applied all 16 Flyway migrations to PostgreSQL
16, served the SPA, and reported `healthy`. The GitHub workflow now builds the
image on every push.

---

## 2. Changes made in this pass

1. **`.env.production.example`** — a complete, comment-heavy template for the
   host environment, including the variables the backend needs, the six Stripe
   values, the mail paths, the corpus settings, and the build-time `VITE_*`
   values.
2. **`Dockerfile`** — accepts `VITE_API_URL`, `VITE_POSTHOG_KEY`, and
   `VITE_POSTHOG_HOST` as build args. Vite inlines these at build time, so
   setting them only on the running container did nothing before.
3. **`.dockerignore`** — now excludes every `.env*` file, not just `.env` and
   `.env.local`. A filled `.env.production` can no longer enter the build
   context. Internal docs and CI/test artifacts are excluded too.
4. **`tools/check-production-env.mjs`** — a preflight that refuses the public
   JWT placeholder, H2, console mail, localhost origins, a half-configured
   Stripe set, and the unsafe-production escape hatch. It also warns about
   Gmail-only signup, disabled analytics, disabled AI, and a local corpus path.
5. **`tools/check-production-env.test.mjs`** — 14 tests for the preflight,
   including the legal-placeholder scan and the explicit SMTP path.
6. **`tools/check-secrets.mjs`** — treats any `*.example` file as a committed
   template rather than a local secret file.
7. **`.github/workflows/ci.yml`** — adds a Docker image build job, so a broken
   Dockerfile fails in CI instead of on the deploy host.
8. **`package.json`** — adds `check:production-env` and includes the new test in
   `test:tools`.
9. **`README.md`** — corrects the stale “there is no git repository here yet”
   line and documents the build-arg and preflight flow.
10. **Preflight legal check** — `check-production-env` now refuses the ten
    bracketed placeholders in `src/pages/Terms.tsx` and `src/pages/Privacy.tsx`,
    so draft legal text cannot ship by accident.

---

## 3. Launch blockers

### P0 — must be closed before the first real user

| # | Blocker | Why it blocks | Owner |
| --- | --- | --- | --- |
| 1 | No deployed host or domain | There is nothing to point a user or investor at | You |
| 2 | No managed PostgreSQL | The production guard refuses H2; accounts would vanish on redeploy | You |
| 3 | No mail provider + verified SPF/DKIM/DMARC | Nobody can complete signup | You |
| 4 | No private `JWT_SECRET` in the host | Anyone with the source could forge a session | You |
| 5 | Stripe live keys, four price IDs, webhook secret | Checkout is hidden until all six are set | You |
| 6 | Legal pages still contain bracketed placeholders: `[Company legal name]`, `[registered address]`, `[privacy contact email]`, `[legal contact email]`, `[postal address]`, `[representative name and address]`, `[currency]`, `[liability floor]`, `[jurisdiction]`, `[venue]` | Publishing draft legal text as final is a compliance risk; the preflight now refuses it | You + counsel |
| 7 | No database backups or restore drill | Accounts are the only non-reproducible asset | You |
| 8 | No uptime or error alerting | You will learn about outages from users | You |

### P1 — close before or immediately after launch

| # | Item | Action |
| --- | --- | --- |
| 9 | Docker image build | Closed: verified locally and in the new CI job |
| 10 | Training corpus on local disk | If `TRAINING_CORPUS_ENABLED=true`, mount a persistent volume at `TRAINING_CORPUS_DIR`; otherwise leave it off |
| 11 | Rate limits are in-memory | Fine for one instance; a second replica needs a shared limiter |
| 12 | Schedulers are single-instance | Keep one app replica until sourcing/automation get a shared lock |
| 13 | Analytics is compile-time | Pass `--build-arg VITE_POSTHOG_KEY=...`; a runtime variable will not enable it |
| 14 | Signup defaults to Gmail-only | Set `SIGNUP_ALLOWED_DOMAINS=` (any mailbox) or a deliberate list |
| 15 | Auto-apply platform risk | Counsel review of the extension’s behaviour against target-site terms; keep the human in the loop |
| 16 | No error tracking | Add Sentry, GlitchTip, or host-native error alerts |

### P2 — can wait

| # | Item | Note |
| --- | --- | --- |
| 17 | Bundle is 527 kB minified | Acceptable for launch; code-split the heaviest routes later |
| 18 | No structured request logs | Add request ids and JSON logs when traffic justifies it |
| 19 | `README.md` is internal but public by default | Keep the repo private; move internal docs out before publishing |
| 20 | `docker-compose.yml` full profile bypasses the guard | Demo only; never use `APP_ALLOW_UNSAFE_PRODUCTION=true` in production |

---

## 4. Deploy runbook (single container, managed PostgreSQL)

The exact host is a choice; the sequence is the same on Fly.io, Render,
Railway, ECS, or a VPS with Docker.

### 4.1 Provision the database

1. Create a managed PostgreSQL 14+ instance.
2. Create a database `pelagic` and a dedicated user.
3. Require TLS. The JDBC URL usually needs `?sslmode=require`.
4. Note the host, port, database, user, and password.
5. Confirm the host allows connections from the app’s egress addresses.

Flyway runs on startup. Do not run migrations by hand.

### 4.2 Provision mail

1. Create a SendGrid or Postmark account.
2. Verify the sending domain.
3. Publish SPF, DKIM, and DMARC. Start DMARC at `p=none`, then move to
   `quarantine` after the reports look clean.
4. Create the API key or server token.
5. Send a test message to a Gmail and an Outlook inbox; check spam placement.

### 4.3 Provision Stripe

1. Complete the Stripe business verification.
2. Create four prices: Starter monthly ($19), Starter annual ($15/month billed
   annually), Pro monthly ($79), Pro annual ($63/month billed annually).
3. Copy the four `price_...` IDs.
4. Copy the secret key and create a webhook signing secret.
5. Register `https://<domain>/api/billing/webhook` for:
   - `checkout.session.completed`
   - `customer.subscription.created`
   - `customer.subscription.updated`
   - `customer.subscription.deleted`
6. Test in test mode first: checkout, webhook delivery, portal, cancellation.

### 4.4 Fill the environment

```powershell
Copy-Item .env.production.example .env.production
# Edit .env.production. Every P0 value must be real.
npm run check:production-env -- .env.production
```

The preflight must print `PASS`. Warnings are acceptable only when you have
decided they are.

### 4.5 Build and run

```powershell
docker build `
  --build-arg VITE_POSTHOG_KEY="<optional PostHog project key>" `
  -t pelagic:0.1.0 .

docker run -d --name pelagic `
  --env-file .env.production `
  -p 8080:8080 `
  -v pelagic-training:/var/lib/pelagic/training `
  --restart unless-stopped `
  pelagic:0.1.0
```

The image starts with `SPRING_PROFILES_ACTIVE=prod` and refuses to boot on the
public JWT placeholder, console-only mail, or H2.

If the training corpus is off, the volume is harmless. If it is on, the volume
is required; a container filesystem is ephemeral.

### 4.6 Verify

```powershell
curl.exe -fsS https://<domain>/api/health
# {"status":"ok","timestamp":"..."}

curl.exe -fsS https://<domain>/api/health/ready
# {"status":"ok","timestamp":"...","database":"up"}
```

`/api/health` is liveness for Render. `/api/health/ready` also checks the
database and returns `503` with `"database":"down"` when it cannot answer. Then
run the automated and manual smoke tests in section 5.

### 4.7 Backups and monitoring

1. Enable daily automated PostgreSQL snapshots, and point-in-time recovery if the
   plan supports it. See [`BACKUP-RESTORE.md`](BACKUP-RESTORE.md).
2. Run the local restore drill (`npm run backup:drill`); it restores every public
   table into a scratch database and compares row counts.
3. Restore one production snapshot into a new instance and time it.
4. Add an external uptime check on `/api/health/ready`; keep `/api/health` as the
   Render liveness check. See [`MONITORING.md`](MONITORING.md).
5. Add alerts for 5xx rate, restart loops, database storage/connections, failed
   Stripe webhooks, mail bounces, and backup failures.
6. Keep the last known-good image tag for rollback.

---

## 5. Launch smoke test

### Automated pre-check

Run this from the deployment host or your laptop against the public origin:

```powershell
npm run smoke:deploy -- https://<domain>

# Include the authenticated checks with an account you already control:
$env:SMOKE_EMAIL = 'smoke@<domain>'
$env:SMOKE_PASSWORD = '<password>'
npm run smoke:deploy -- https://<domain>
```

The script is read-only. It checks liveness, database readiness, the SPA, the
runtime config (including that verification codes are not console-only),
anonymous rejection on a protected route, `robots.txt`, and the browser
hardening headers. It never creates an account, sends mail, or writes a row.

### Manual checklist

Run this from a clean browser profile, not your admin session.

- [ ] `/api/health` returns `ok` over HTTPS.
- [ ] Sign up with a real mailbox.
- [ ] The verification email arrives; the code works.
- [ ] Resend works and invalidates the old code.
- [ ] Password reset works.
- [ ] Evaluate the sample resume against a sample posting.
- [ ] Upload a PDF and a DOCX; both parse.
- [ ] Run the deterministic editor; the resume downloads.
- [ ] If AI is configured: run the AI editor, confirm bracketed additions, and
      confirm an unmarked rewrite is discarded.
- [ ] Save a role to the tracker.
- [ ] Start checkout in test mode; pay with `4242 4242 4242 4242`.
- [ ] The webhook marks the account as Starter.
- [ ] Open the billing portal; cancel; the entitlement returns to Free.
- [ ] Export the account; the download contains the expected fields and no
      secrets or other accounts’ data.
- [ ] Delete the account; the data is gone and the session is invalid.
- [ ] Check the server log for errors and the mail provider for bounces.
- [ ] Switch Stripe to live mode and repeat one real low-value purchase.

---

## 6. Rollback

1. Deploy the previous image tag; the database schema is forward-only, so do not
   roll back Flyway by hand.
2. If a migration is incompatible with the previous image, restore the last
   snapshot instead of running a down-migration.
3. Disable the Stripe webhook endpoint if it is delivering bad events.
4. Keep the previous `.env.production` values; a rollback is not the time to
   rotate secrets.

---

## 7. Go / no-go

Launch only when all of these are true:

- [ ] `npm run check:production-env -- .env.production` prints `PASS`.
- [ ] The production guard passes without `APP_ALLOW_UNSAFE_PRODUCTION`.
- [ ] `npm run smoke:deploy -- https://<domain>` prints `PASS`.
- [ ] A stranger can complete the full smoke test.
- [ ] `npm run backup:drill` passes, and a production restore has been timed.
- [ ] An external uptime monitor checks `/api/health/ready` and alerts you.
- [ ] A keyed sourcing board has its credential, or it is removed from the list.
- [ ] Uptime and error alerts reach you.
- [ ] Legal pages have real entity, jurisdiction, contact, and refund details.
- [ ] You have one real paying customer or a signed pilot.

---

## 8. Day 10 production-readiness pass (2026-11-11)

This pass turned the launch checklist into executable checks.

### Added

- **`HealthController`** — `/api/health` is liveness; `/api/health/ready` runs
  `select 1` and returns `503` with `"database":"down"` when the database cannot
  answer. The old static health method was removed from `EvaluationController`,
  and `SecurityConfig` permits both paths.
- **`tools/smoke-deploy.mjs`** — a read-only deployment smoke test with optional
  `SMOKE_EMAIL`/`SMOKE_PASSWORD` checks. `tools/smoke-deploy.test.mjs` covers the
  healthy, degraded, unprotected-route, and missing-header cases.
- **`tools/backup-restore.ps1`** — dumps the database, restores into a scratch
  database, compares every public table's row count, and drops the scratch
  database. It refuses a non-local host without `-Force`.
- **`tools/check-production-env.mjs`** — a keyed Adzuna, Jooble, or Careerjet
  board without its credential is now a blocker; unused credentials are warnings.
- **`BACKUP-RESTORE.md`** and **`MONITORING.md`** — the restore, retention, and
  alerting runbooks.

### Verified

| Check | Command | Result |
| --- | --- | --- |
| Frontend production build | `npm run build` | Pass |
| Backend tests | `.\mvnw.cmd test` | 448 pass |
| Tool tests | `npm run test:tools` | 50 pass |
| Local restore drill | `npm run backup:drill` | 15 tables, every row count matches, 3.0 s |
| Local smoke test | `npm run smoke:deploy -- http://localhost:8080` | 14 pass, 1 skipped (auth) |
| Secret scan | `npm run check:secrets` | Pass |
| Dependency scan | `npm run check:dependencies` | Pass |

### Still blocked externally

- Domain/host and a managed PostgreSQL database.
- Real mail delivery with SPF, DKIM, and DMARC.
- A private `JWT_SECRET`.
- A live Stripe account, four prices, and a webhook signing secret.
- A monitoring account, alert routing, and a phone number for P1.
- Real legal entity, jurisdiction, contact, and refund details (10 placeholders).
- Real Adzuna, Jooble, and Careerjet keys if those boards are enabled.

Day 10 is 2026-11-16. The application code is ready for the gate; the external
accounts, credentials, and legal review are not.
