# Deploy Pelagic on Render

> **Do this when you are ready to pay for hosting and a database.** Nothing here
> creates an account for you. The first deploy can be done without enabling
> analytics, the corpus or the AI editor, which keeps the build args and the
> privacy surface small.

**Target:** one Docker web service and one managed PostgreSQL database, both on
Render, with a custom domain, HTTPS, real mail and Stripe. The site and API share
one origin.

**Time:** about 1–2 hours of setup, plus DNS propagation and Stripe verification.
**Cost:** check Render's current pricing. Use paid plans for a production launch;
the free web service spins down and the free database is not a production
database.

---

## 0. What you need before starting

- [ ] A domain you control, with access to its DNS.
- [ ] A Render account with billing enabled.
- [ ] A SendGrid (or Postmark) account and a verified sending domain.
- [ ] A Stripe account with business verification started.
- [ ] This repository pushed to GitHub.
- [ ] A password manager and a way to generate secrets.

Do not put any secret in the repository, in a build arg, or in a screenshot.

---

## 1. Create the database

1. In Render, choose **New → PostgreSQL**.
2. Pick the region closest to your users.
3. Choose a paid plan that includes the backups you need. Confirm the backup
   retention and whether point-in-time recovery is available.
4. Name it `pelagic-db`.
5. After it is ready, copy the **internal connection string**. It looks like:

   ```text
   postgres://pelagic:password@dpg-xxxx-a/pelagic
   ```

6. Convert it to a JDBC URL for the app:

   ```text
   jdbc:postgresql://dpg-xxxx-a:5432/pelagic?sslmode=require
   ```

   If Render gives you a host with a port, keep the port. If it gives you an
   internal hostname without a port, use `5432`. The preflight warns when a
   remote URL has no `sslmode`.

7. Keep the username and password for the web service's environment variables.

**Do not** connect from your laptop to the internal hostname. Use Render's
external URL only for a deliberate restore or inspection, and delete that access
when you are done.

---

## 2. Create the web service

1. Choose **New → Web Service** and connect the GitHub repository.
2. Runtime: **Docker**.
3. Dockerfile path: `./Dockerfile`.
4. Health check path: `/api/health`.
5. Region: the same region as the database.
6. Instance count: **1**. The rate limiter is in-memory per instance and the
   corpus disk is single-instance; do not scale horizontally until those are
   externalized.
7. Plan: a paid instance with enough memory for the JVM. Start small, watch the
   logs, and scale only when metrics justify it.

### First deploy: leave the build args empty

For the first deploy, leave `VITE_API_URL`, `VITE_POSTHOG_KEY` and
`VITE_POSTHOG_HOST` empty. The site and API share an origin, and analytics is
optional. This means no Docker build args are needed.

If Render exposes Docker build args in the dashboard, or you use a Blueprint that
supports them, set only the public values:

```text
VITE_API_URL=
VITE_POSTHOG_KEY=
VITE_POSTHOG_HOST=https://us.i.posthog.com
```

`VITE_*` values are compiled into the browser bundle. Changing them later
requires a rebuild, not just a restart. Never pass a server secret as a build
arg.

---

## 3. Set the environment variables

Add these in the Render service's **Environment** tab. Copy the names from
`.env.production.example`; this is the short list that matters.

### Runtime and database

```text
SPRING_PROFILES_ACTIVE=prod
APP_ALLOW_UNSAFE_PRODUCTION=false
SPRING_DATASOURCE_URL=jdbc:postgresql://<internal-host>:5432/pelagic?sslmode=require
SPRING_DATASOURCE_USERNAME=<database-user>
SPRING_DATASOURCE_PASSWORD=<database-password>
JWT_SECRET=<at-least-32-random-bytes>
```

Generate the JWT secret locally, not in a chat:

```powershell
$b = New-Object byte[] 32
[Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b)
"JWT_SECRET=" + (($b | ForEach-Object { $_.ToString('x2') }) -join '')
```

### Public URLs

```text
APP_FRONTEND_URL=https://your-domain.example
APP_ALLOWED_ORIGINS=https://your-domain.example
```

`APP_ALLOWED_ORIGINS` must include `APP_FRONTEND_URL`. The preflight now fails if
it does not.

### Mail

```text
MAIL_PROVIDER=sendgrid
SENDGRID_API_KEY=<sendgrid-api-key>
MAIL_FROM=no-reply@your-domain.example
```

The From address must be on the domain you authenticate with SendGrid. The
preflight refuses the local default and warns on placeholder domains.

### Sign-up and terms

```text
SIGNUP_ALLOWED_DOMAINS=
SIGNUP_VERIFY_MX=true
TERMS_VERSION=<the version you actually published>
```

Leave `SIGNUP_ALLOWED_DOMAINS` empty for a general launch, or set it to the
domains of your design partners for a private pilot.

### Stripe

```text
STRIPE_SECRET_KEY=<live secret key>
STRIPE_WEBHOOK_SECRET=<signing secret from the webhook endpoint>
STRIPE_STARTER_MONTHLY_PRICE_ID=<price_...>
STRIPE_STARTER_ANNUAL_PRICE_ID=<price_...>
STRIPE_PRO_MONTHLY_PRICE_ID=<price_...>
STRIPE_PRO_ANNUAL_PRICE_ID=<price_...>
```

All six are required before checkout is offered. A `sk_test_` key is a warning in
the preflight and will not charge real cards.

### Optional: AI editor

```text
OPENAI_API_KEY=
OPENAI_BASE_URL=https://api.openai.com/v1
OPENAI_MODEL=gpt-4
```

Leave the key empty for the first deploy if you want the deterministic editor
only. When you enable it, confirm the provider's data-retention and no-training
terms first.

### Optional: consented corpus

For the first deploy, leave it off:

```text
TRAINING_CORPUS_ENABLED=false
```

If you enable it later:

1. Create a Render persistent disk mounted at `/var/lib/pelagic`.
2. Set `TRAINING_CORPUS_DIR=/var/lib/pelagic/training`.
3. Generate a base64-encoded 32-byte AES key and set
   `TRAINING_CORPUS_KEY=<key>`.
4. Confirm the retention days and quotas.
5. Remember that a disk pins the service to one instance and can make deploys
   slower.

### Sourcing, automation and rate limits

Keep the defaults from `.env.production.example` for the first deploy:

```text
SOURCING_ENABLED=true
SOURCING_BOARDS=greenhouse:stripe,greenhouse:datadog,greenhouse:figma,ashby:linear,ashby:posthog,lever:spotify,remoteok:all,remotive:all,arbeitnow:all
AUTOMATION_SCHEDULER_ENABLED=true
AUTOMATION_DAILY_LIMIT=22
RATE_LIMIT_ENABLED=true
SAVED_SEARCH_DIGEST_ENABLED=true
```

`SAVED_SEARCH_DIGEST_ENABLED` sends at most one saved-search email per account
per day, only to verified addresses and only when a search has new roles. Leave
it `false` until the mail domain has SPF, DKIM and DMARC, because a digest that
lands in spam teaches people to distrust the sender. The schedule is UTC.

Change `SOURCING_BOARDS` to the employers and feeds you actually want. Remote OK,
Remotive and Arbeitnow are public feeds and need no key. Adzuna, Jooble and
Careerjet are keyed search APIs: add a saved search such as
`adzuna:gb:software-engineer:london`, then set the matching
`SOURCING_ADZUNA_APP_ID`/`SOURCING_ADZUNA_APP_KEY`, `SOURCING_JOOBLE_API_KEY`, or
`SOURCING_CAREERJET_AFFID`. A keyed board without its key is reported as a failed
board and does not stop the rest of the refresh. The production preflight refuses
a keyed board without its credential, so the mistake is caught before deploy. The
sourcing feed reads public postings; it does not send the user's identity to the
boards.

---

## 4. Add the custom domain

1. In Render, add the custom domain to the web service.
2. Render shows the DNS records to create. Add them at Cloudflare (or your DNS
   provider).
3. If you use Cloudflare's proxy, start with **DNS only** until Render issues the
   certificate and the health check passes. Then decide whether to proxy.
4. Set `APP_FRONTEND_URL` and `APP_ALLOWED_ORIGINS` to the final HTTPS origin.
5. Wait for the certificate and for DNS to propagate.

**Check:**

```powershell
curl.exe -I https://your-domain.example/api/health
curl.exe -I https://your-domain.example/
```

Both should return 200 (or the health endpoint's JSON). If the site loads but the
API returns CORS errors, check that `APP_ALLOWED_ORIGINS` exactly matches the
origin in the browser.

---

## 5. Authenticate the sending domain

In SendGrid:

1. Add the domain you use in `MAIL_FROM`.
2. Add the DKIM records SendGrid gives you.
3. Add an SPF record that authorizes SendGrid. Do not create two SPF records for
   the same domain.
4. Add a DMARC record. Start with monitoring:

   ```text
   v=DMARC1; p=none; rua=mailto:dmarc@your-domain.example
   ```

   Move to `p=quarantine` after you confirm legitimate mail passes.
5. Send a test to a Gmail address and an Outlook address. Check the headers and
   the spam folder.

Do not launch until verification, password reset and deletion emails arrive.
A sign-up that cannot verify its email is not a working sign-up.

---

## 6. Configure Stripe

1. Complete business verification. It can take days; start it early.
2. Create four prices: Starter monthly, Starter annual, Pro monthly, Pro annual.
3. Copy the four `price_...` ids into the environment.
4. Add a webhook endpoint:

   ```text
   https://your-domain.example/api/billing/webhook
   ```

5. Subscribe it to:

   - `checkout.session.completed`
   - `customer.subscription.created`
   - `customer.subscription.updated`
   - `customer.subscription.deleted`

6. Copy the signing secret into `STRIPE_WEBHOOK_SECRET`.
7. Use the Stripe CLI to replay a test event against a staging deployment before
   you take a real payment.

The webhook is public at the HTTP layer; its authentication is the Stripe
signature over the raw body. Do not put it behind a JWT filter.

---

## 7. Deploy and watch

1. Trigger the deploy.
2. Watch the build logs. The image builds the site, then the API, then starts the
   JVM.
3. Watch the runtime logs for Flyway migrations and the production guard.
4. A refusal is a feature: the guard will stop the container if the JWT secret is
   the repository placeholder, mail is console-only, the database is H2, an
   origin is localhost, or Stripe is half-configured.

**Expected first-boot sequence:**

- Flyway applies the migrations.
- The app starts on `$PORT`.
- `/api/health` returns ok.
- `/api/health/ready` returns ok with `"database":"up"`.
- `/` returns the site.

If the health check fails, read the logs before changing anything. The most
common causes are a bad JDBC URL, a missing database password, a missing mail
credential, or a JWT secret shorter than 32 bytes.

---

## 8. Run the smoke test

First run the automated, read-only check against the public origin:

```powershell
npm run smoke:deploy -- https://your-domain.example

# Optional: include the authenticated checks with an account you control.
$env:SMOKE_EMAIL = 'smoke@your-domain.example'
$env:SMOKE_PASSWORD = '<password>'
npm run smoke:deploy -- https://your-domain.example
```

It checks liveness, database readiness, the SPA, the runtime config, anonymous
rejection on a protected route, `robots.txt`, and the browser hardening headers.
It never creates an account or writes a row.

Then use `PRODUCTION-READINESS.md` section 5 as the manual source of truth. The minimum:

- [ ] `GET /api/health` returns 200 and `/api/health/ready` reports
      `"database":"up"`.
- [ ] `GET /` returns 200 and loads the app.
- [ ] Sign up with a real mailbox you control; the verification email arrives.
- [ ] Sign in, sign out, and sign in again.
- [ ] Evaluate a resume against a real posting; the scores, evidence and gaps
      render.
- [ ] Save the result to the tracker; the report is attached.
- [ ] Download the account export; it is valid JSON and includes the expected
      sections.
- [ ] Delete the test account; sign-in stops working and the corpus files are
      gone.
- [ ] Request a password reset; the email arrives and the new password works.
- [ ] Install the extension unpacked, point it at the site, claim a task, and fill
      a test form. A CAPTCHA or multi-step form should stop it, not bypass it.
- [ ] When billing is live, make one real low-value purchase, confirm the
      subscription, then cancel and confirm the webhook updates the account.
      This step costs money; do it only when you are ready.

---

## 9. Backups and restore

See [`BACKUP-RESTORE.md`](BACKUP-RESTORE.md) for the full runbook, retention
targets, and the local drill. The short version:

1. Confirm the database plan's backup schedule, retention, and point-in-time
   recovery window.
2. Run `npm run backup:drill` locally to prove the dump, restore, and row-count
   comparison path.
3. Create a restore into a new database, not over the production one.
4. Point a staging service at the restored database.
5. Verify `/api/health/ready`, sign-in and one evaluation.
6. Record the restore time and the last known-good backup.
7. Delete the restored database when you are done.

A backup you have never restored is a hope, not a backup.

---

## 10. Monitoring and alerts

See [`MONITORING.md`](MONITORING.md) for the full runbook. The minimum:

- Use `/api/health` as the Render health check (liveness). A database blip should
  not restart a healthy JVM.
- Add a Better Stack (or equivalent) HTTP check on
  `https://your-domain.example/api/health/ready` every minute, with a keyword
  check for `"database":"up"` and an alert after two failures.
- Send alerts to an inbox you actually read, and to a phone for a hard down.
- Keep Render's logs for the longest period the plan allows.
- Add error tracking only if you will wire the SDK; do not block launch on it.
- Watch the first 48 hours for 5xx responses, mail bounces, Stripe webhook
  failures and database connection errors.

---

## 11. Rollback

1. If a deploy is bad, redeploy the previous commit from Render.
2. If a migration is the problem, do not run a down-migration blindly. Restore
   the last known-good database into a new instance, point the service at it, and
   document what happened.
3. Keep migrations forward-only. The next deploy should include a fix, not a
   hand-edited schema.
4. Rotate any secret that was exposed during the incident.

---

## 12. What is deliberately skipped until you are ready to pay or involve users

- Creating the Render, SendGrid and Stripe accounts.
- Buying the domain and the paid database plan.
- Sending real mail to other people.
- Taking a real payment.
- Booking user calls or contacting design partners.
- Counsel review and the ten legal replacements.

Those are tracked in `WEEK-0-BRIEF.md` and `WEEK-0-TRACKER.md`. When you are ready,
do them in this order: domain → database → web service → mail → Stripe → legal →
preflight → deploy → smoke test.

---

## 13. Launch gate

Do not open sign-ups until all of these are true:

- [ ] `npm run check:production-env -- .env.production` prints `PASS`.
- [ ] The production guard passes without `APP_ALLOW_UNSAFE_PRODUCTION`.
- [ ] `npm run smoke:deploy -- https://your-domain.example` prints `PASS`.
- [ ] `npm run backup:drill` passes locally, and a production restore has been
      timed.
- [ ] The external uptime monitor checks `/api/health/ready` and reaches you.
- [ ] Mail, Stripe, and legal details are real, not placeholders.
- [ ] A stranger can complete the manual smoke test in
      `PRODUCTION-READINESS.md` section 5.
