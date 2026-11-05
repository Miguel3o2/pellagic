# Production Readiness Audit

**Date:** 2026-11-05  
**Commit:** `97dee2c` plus the launch-hardening changes in this working tree  
**Verdict:** The application is structurally ready to deploy. The remaining
launch blockers are external accounts, credentials, and legal review — not
application code.

> Internal document. Do not publish.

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
```

Then run the smoke test in section 5.

### 4.7 Backups and monitoring

1. Enable daily automated PostgreSQL snapshots.
2. Restore one snapshot into a scratch database and time it.
3. Add an uptime check on `https://<domain>/api/health` from outside the host.
4. Add an alert for 5xx rate, restart loops, and failed webhook deliveries.
5. Keep the last known-good image tag for rollback.

---

## 5. Launch smoke test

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
- [ ] A stranger can complete the full smoke test.
- [ ] Backups exist and a restore has been timed.
- [ ] Uptime and error alerts reach you.
- [ ] Legal pages have real entity, jurisdiction, contact, and refund details.
- [ ] You have one real paying customer or a signed pilot.
