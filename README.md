# Pelagic — owner's manual

> **This file is for you, not for users.** It contains secrets, deploy commands
> and internal limits. Do not send anyone here: the product documentation — the
> part users are meant to read — is in [`docs/`](docs/README.md). Users use the
> product; they do not install it.
>
> Wherever this repository ends up hosted, `README.md` is public by default. Keep
> the repository private, or move this file out of it before publishing.

Score a resume against a specific job posting — axis scores, keyword evidence,
ATS parse checks, and an honest gap report. When a resume needs work, a local
deterministic editor tightens it to the posting. It never invents experience:
missing skills are reported, not inserted.

- **Frontend** — React 19 + Vite + TypeScript (`src/`)
- **Backend** — Java 17 + Spring Boot 3.5 (`java-backend/`), PostgreSQL or H2

For the security, database, operations and testing review — what was checked, what
was fixed and what was deliberately left alone — see
[`ENGINEERING-REVIEW.md`](ENGINEERING-REVIEW.md).

---

## Contents

- [Prerequisites](#prerequisites)
- [Quick start (development)](#quick-start-development)
- [Database](#database)
- [Configuration](#configuration)
- [Build](#build)
- [Deploy](#deploy)
- [Your next steps](#your-next-steps)
- [Before you ship](#before-you-ship)
- [Tests](#tests)
- [Pages](#pages)
- [Project layout](#project-layout)
- [Notes and limits](#notes-and-limits)

---

## Prerequisites

| Need | Version | Check |
| --- | --- | --- |
| Java (JDK) | 17 or newer | `java -version` |
| Node.js | 22 or newer | `node -v` |
| npm | ships with Node | `npm -v` |
| Maven | **not needed** | `mvnw.cmd` (Windows) and `mvnw` (macOS, Linux) ship with the repo |

Nothing else is required to boot on the zero-setup fallback: the backend creates
its own H2 file under `java-backend/data/` on first run. The recommended
development setup uses PostgreSQL, so install PostgreSQL 14 or newer if you do
not already have it; the start script finds the installed binaries. See
[Database](#database).

If `java -version` reports something older than 17, install a JDK 17+ (Eclipse
Temurin and the Microsoft Build of OpenJDK both work) before continuing.

---

## Quick start (development)

Two processes. Start the API first.

**1. Backend** (http://localhost:8080)

Development uses PostgreSQL, the same database production uses. One helper
initializes a private cluster on `127.0.0.1:5433` on first run, starts it, and
then starts the API against it:

```powershell
.\tools\start-backend.ps1 -Postgres # starts the API and the private cluster
.\tools\stop-backend.ps1 -Postgres  # stops both
```

`-Postgres` uses a dedicated data directory under
`%LOCALAPPDATA%\Pelagic\pgdata`; it never touches a native PostgreSQL service on
`:5432`, and it listens on localhost only. Run `.\tools\start-postgres.ps1` on
its own if you want the database without the API. See [Database](#database) for
the full picture and for copying existing H2 data across.

If you would rather not install PostgreSQL, the zero-setup fallback is an
embedded H2 file at `java-backend/data/pelagic.mv.db`, which Flyway builds on
first run. It is single-writer, so it is only for one local process:

```powershell
cd java-backend
.\mvnw.cmd spring-boot:run        # macOS/Linux: ./mvnw spring-boot:run
```

That block is the only one that changes directory; the commands below start
from the repository root.

To have verification codes **emailed** rather than printed to the console, put
your Gmail app password in `java-backend/.env` and use the helper scripts, which
load that file and manage the process:

```powershell
Copy-Item java-backend\.env.example java-backend\.env   # then fill in the two values
.\tools\start-backend.ps1 -Postgres                     # -Rebuild after changing Java code
.\tools\stop-backend.ps1 -Postgres
```

`spring-boot:run` does **not** read `java-backend/.env` — only the helper script
does, because Java has no notion of that file. The script prints which delivery
mode the backend came up in, so you can see at a glance whether mail is live.

**2. Frontend** (http://localhost:5173)

```powershell
npm install
npm run dev
```

Open http://localhost:5173. The Vite dev server proxies `/api`, `/oauth2` and
`/login/oauth2` to the backend, so there is no CORS setup in development.

Sign up with an email and password. Sign-up currently accepts **Gmail addresses
only** (see [Who can sign up](#who-can-sign-up)). No email server is required
locally — the 6-digit verification code is printed in the **backend console**
unless `SPRING_MAIL_HOST` is set, in which case it is emailed instead.

### Checking they are up

| Service | Ready when its log shows | Try |
| --- | --- | --- |
| Backend | `Tomcat started on port 8080` and `Started JobAgenticApplication` | http://localhost:8080/api/config |
| Frontend | `Local: http://localhost:5173/` | http://localhost:5173 |

The backend takes roughly 15–40 s on first start (Maven compiles before it runs);
the frontend is ready in about two seconds. Always start the backend first.

### Stopping them

`Ctrl+C` in each window. If a crashed process leaves a port stuck:

```powershell
Get-NetTCPConnection -LocalPort 8080 -State Listen |
  ForEach-Object { Stop-Process -Id $_.OwningProcess -Force }
```

Use `5173` instead of `8080` for the frontend. Both are safe to stop and restart
at any time — accounts live in the database, not in the process.

> **One backend per port.** With `-Postgres`, the database can be shared, but
> port 8080 still belongs to one process. With the H2 fallback, H2 also gives one
> process exclusive access to the file, so starting a second backend while one is
> already running fails before the web server binds:
>
> ```
> Database may be already in use: "...java-backend/data/pelagic.mv.db"
> The file is locked: ... [2.2.224/7]
> ```
>
> Stop the running copy first with the command above. If you need more than one
> backend process, use PostgreSQL.

### Run both from one window (optional)

Run this from the project root:

```powershell
$root = (Get-Location).Path
Start-Job -ArgumentList $root -ScriptBlock { param($r) Set-Location "$r\java-backend"; .\mvnw.cmd spring-boot:run } | Out-Null
Start-Job -ArgumentList $root -ScriptBlock { param($r) Set-Location $r; npm run dev } | Out-Null

Get-Job                            # Running = still up
Receive-Job -Wait -AutoRemoveJob   # stream both logs here (Ctrl+C stops watching)
Stop-Job *; Remove-Job *           # stop both servers
```

---

## Database

Accounts are stored in a real database and survive restarts.

| Environment | Database | Setup |
| --- | --- | --- |
| Local development | **PostgreSQL** (private cluster, :5433) | `tools/start-postgres.ps1`, then `start-backend.ps1 -Postgres` |
| Quick fallback | **H2** (file, embedded) | none — omit `-Postgres` |
| Tests | **H2** (in-memory) | none |
| Production | **PostgreSQL** | set the variables below |

The schema is owned by **Flyway** migrations in
`java-backend/src/main/resources/db/migration`, and Hibernate runs with
`ddl-auto=validate` — so the entities are checked against the real schema at
startup and can never silently drift from it. The migrations are plain ANSI SQL,
so the same files run on both H2 and PostgreSQL. Flyway 10 moved database
support out of `flyway-core`; `flyway-database-postgresql` is an explicit
dependency, not an optional one. Flyway itself is pinned to `11.20.3` — the last
11.x release — so PostgreSQL 18 is covered without the "newer than tested"
warning while keeping the API Spring Boot 3.5 expects.

### PostgreSQL

The helper scripts use a **private development cluster** under
`%LOCALAPPDATA%\Pelagic\pgdata`:

- PostgreSQL binaries already installed on the machine; the scripts look on
  `PATH`, then under `C:\Program Files\PostgreSQL\`.
- Port `5433`, bound to `127.0.0.1` only, with trust authentication. Do not
  expose this cluster; it is a development convenience.
- The native PostgreSQL service on `:5432` is never touched.
- `start-backend.ps1 -Postgres` starts the cluster automatically if it is down.
- `stop-backend.ps1 -Postgres` stops the API and then the cluster.

To point at a different PostgreSQL server, set the usual variables and start the
backend any way you like:

```powershell
$env:SPRING_DATASOURCE_URL="jdbc:postgresql://host:5432/pelagic"
$env:SPRING_DATASOURCE_USERNAME="pelagic"
$env:SPRING_DATASOURCE_PASSWORD="..."
.\tools\start-backend.ps1
```

Docker is an alternative for the database. If a native PostgreSQL already owns
`:5432`, publish Compose elsewhere:

```powershell
$env:POSTGRES_PORT="5433"
docker compose up -d
$env:SPRING_DATASOURCE_URL="jdbc:postgresql://localhost:5433/pelagic"
$env:SPRING_DATASOURCE_USERNAME="pelagic"
$env:SPRING_DATASOURCE_PASSWORD="pelagic"
```

### Copying existing H2 data

The H2 file from before the move is still a valid backup. To bring its accounts,
roles, resumes, profiles and sourcing decisions into PostgreSQL:

```powershell
.\tools\stop-backend.ps1
.\tools\start-backend.ps1 -Postgres   # let Flyway create the schema
.\tools\stop-backend.ps1
.\tools\copy-h2-to-postgres.ps1 -Replace
.\tools\start-backend.ps1 -Postgres
```

`-Replace` truncates the target first; use it only when the target is the fresh
development database. The copy preserves ids, copies parents before children,
and advances every identity sequence. It does not copy
`flyway_schema_history`; the target keeps its own history. The H2 file is never
deleted by the script.

`V11__backfill_applied_at.sql` gives older `APPLIED` rows the best available
date: the latest event that entered `APPLIED`, otherwise `updated_at`, then
`created_at`, then the migration clock. The event log is the real answer when it
exists; the fallbacks are only for rows older than the log.

Migrations run automatically on startup. To add a change, add the next numbered
file — never edit an applied migration.

To reset the local PostgreSQL cluster, stop both and delete
`%LOCALAPPDATA%\Pelagic\pgdata` (this destroys its data). To reset the H2
fallback, stop the backend and delete `java-backend/data/`.

---

## Configuration

Everything environment-specific or secret is read from environment variables.
The backend ships with safe local defaults; production must set the secrets.

| Variable | Default | Purpose |
| --- | --- | --- |
| `PORT` | `8080` | Backend HTTP port |
| `SPRING_DATASOURCE_URL` | embedded H2 file | JDBC URL, e.g. `jdbc:postgresql://host:5432/pelagic` |
| `SPRING_DATASOURCE_USERNAME` | `sa` | Database user |
| `SPRING_DATASOURCE_PASSWORD` | *(empty)* | Database password |
| `JWT_SECRET` | dev placeholder | **Required in production.** ≥ 32 bytes. Also keys the verification- and reset-code hashes |
| `SPRING_PROFILES_ACTIVE` | *(unset)* | Set to `prod` to deploy: enables the [startup checks](#before-you-ship) and quietens logging |
| `APP_ALLOW_UNSAFE_PRODUCTION` | `false` | Overrides the production startup checks. Only for a deliberate exception |
| `JWT_EXPIRATION` | `86400000` | Token lifetime in ms |
| `APP_FRONTEND_URL` | `http://localhost:5173` | Where users load the site; OAuth sends them back here |
| `APP_ALLOWED_ORIGINS` | `http://localhost:5173` | Comma-separated CORS allow-list (only needed for split deployments) |
| `OPENAI_API_KEY` | *(unset)* | Optional. Key for the AI editor; unset means those endpoints return 503 |
| `OPENAI_BASE_URL` | `https://api.openai.com/v1` | Optional. Any OpenAI-compatible endpoint (Groq, OpenRouter, Gemini, Ollama) |
| `OPENAI_MODEL` | `gpt-4` | Optional. Model id the chosen provider serves |
| `APP_COMPOSER_ENABLED` | `false` | Explicit switch for the AI application composer. Off means deterministic packets only |
| `APP_COMPOSER_PROVIDER` | `none` | `openai` or `none`; a provider is wired only when this is set explicitly |
| `APP_COMPOSER_API_KEY` | *(unset)* | Composer provider key. Read from the environment; never logged |
| `APP_COMPOSER_BASE_URL` | `https://api.openai.com/v1` | OpenAI-compatible endpoint for the composer |
| `APP_COMPOSER_MODEL` | `gpt-4o-mini` | Composer model id |
| `APP_COMPOSER_MAX_COST_CENTS` | `10` | Per-composition token-cost cap; exceeding it falls back to the deterministic packet |
| `APP_COMPOSER_COST_PER_1K_TOKENS_MICROS` | `10000` | Ledger estimate in millionths of a dollar per 1K tokens |
| `APP_COMPOSER_TIMEOUT_SECONDS` | `30` | One bounded provider call; there is no retry loop |
| `RERANKER_ENABLED` | `false` | Optional. Attach the local cross-encoder's advisory second opinion to reports |
| `RERANKER_URL` | `http://127.0.0.1:8090` | Sidecar address; loopback by default |
| `RERANKER_TOKEN` | *(empty)* | Optional bearer token shared with the sidecar |
| `RERANKER_TIMEOUT_MS` | `3000` | Per-call timeout; a slow sidecar is skipped, not waited on |
| `RERANKER_MAX_CHARS` | `40000` | Resume + posting ceiling for the advisory call |
| `TRAINING_CORPUS_ENABLED` | `false` | Opt-in, encrypted storage of consented resume submissions |
| `TRAINING_CORPUS_KEY` | *(unset)* | Base64-encoded 32-byte AES key. Required for storage; a missing key disables it |
| `TRAINING_CORPUS_DIR` | `./data/training/resumes` | Protected corpus directory, outside the web root |
| `TRAINING_CORPUS_RETENTION_DAYS` | `365` | Samples older than this are ignored and monthly files are purged |
| `TRAINING_CORPUS_MAX_SAMPLES` | `500` | Per-account ceiling on encrypted resume samples; writes past it are refused |
| `TRAINING_CORPUS_MAX_FEEDBACK_FILES` | `500` | Per-account ceiling on de-identified suggestion-feedback files |
| `KEYWORD_MIN_SAMPLES` | `20` | Minimum observations before a keyword can be verified; below this it is only an experimental suggestion |
| `KEYWORD_MIN_GROUP` | `5` | Minimum matched and missing observations in each comparison group for verified status |
| `KEYWORD_MIN_LIFT` | `3.0` | Minimum mean-score lift (matched minus missing) for verified status |
| `MAIL_PROVIDER` | *(auto)* | `sendgrid` or `postmark`. When empty, a provider credential is detected automatically |
| `SENDGRID_API_KEY` | *(unset)* | SendGrid API key. Setting it selects SendGrid when `MAIL_PROVIDER` is empty |
| `POSTMARK_SERVER_TOKEN` | *(unset)* | Postmark server token. Setting it selects Postmark when `MAIL_PROVIDER` is empty |
| `POSTMARK_MESSAGE_STREAM` | `outbound` | Postmark message stream |
| `MAIL_TIMEOUT_SECONDS` | `10` | Hosted-provider HTTP timeout |
| `SPRING_MAIL_HOST` / `_PORT` / `_USERNAME` / `_PASSWORD` | *(unset)* | **Required in production** when no hosted provider is configured - without a mail path nobody can verify an account |
| `MAIL_FROM` | `SPRING_MAIL_USERNAME` | From address. Following the mail account is what Gmail requires |
| `SIGNUP_ALLOWED_DOMAINS` | `gmail.com,googlemail.com` | Comma-separated allow-list for sign-up. Empty means any domain |
| `SIGNUP_VERIFY_MX` | `true` | Also require the domain to have mail records, so typos and invented domains are refused |
| `RATE_LIMIT_ENABLED` | `true` | Throttle credential and provider-backed AI endpoints per client IP |
| `RATE_LIMIT_AUTH_REQUESTS` | `20` | Attempts allowed per window, per credential endpoint |
| `RATE_LIMIT_AUTH_WINDOW_SECONDS` | `300` | Length of that window |
| `RATE_LIMIT_AI_REQUESTS` | `30` | Provider-backed AI requests allowed per window, per endpoint |
| `RATE_LIMIT_AI_WINDOW_SECONDS` | `3600` | Length of that window |
| `RATE_LIMIT_WORK_REQUESTS` | `60` | Scoring and feedback requests allowed per window, per endpoint |
| `RATE_LIMIT_WORK_WINDOW_SECONDS` | `3600` | Length of that window |
| `SOURCING_ENABLED` | `true` | Turn the public-board feed and its routes on or off |
| `SOURCING_BOARDS` | Stripe, Datadog, Figma, Linear, PostHog, Spotify, Remote OK, Remotive, Arbeitnow | Comma-separated `provider:token` boards; providers are `greenhouse`, `lever`, `ashby`, `remoteok`, `remotive`, `arbeitnow`, `adzuna`, `jooble`, `careerjet` |
| `SOURCING_SCHEDULER_ENABLED` | `true` | Run the background refresh; a manual refresh still works when this is off |
| `SOURCING_REFRESH_MS` | `21600000` | Scheduled refresh interval (six hours) |
| `SOURCING_INITIAL_DELAY_MS` | `60000` | Wait before the first scheduled refresh |
| `SOURCING_MAX_PER_BOARD` | `250` | Newest postings kept per board per read |
| `SOURCING_MAX_DESCRIPTION_CHARS` | `60000` | Description truncation limit |
| `SOURCING_MIN_REFRESH_INTERVAL_MS` | `300000` | Manual-refresh cooldown (five minutes) |
| `SOURCING_GREENHOUSE_BASE_URL` / `_LEVER_` / `_ASHBY_` | official hosts | Point a client at a fixture or a mirror in tests |
| `SOURCING_REMOTEOK_BASE_URL` / `_REMOTIVE_` / `_ARBEITNOW_` | official hosts | Public feeds; no key is required |
| `SOURCING_ADZUNA_APP_ID` / `_APP_KEY` | *(unset)* | Adzuna credentials. A configured `adzuna:` board is reported as failed without them |
| `SOURCING_ADZUNA_WHAT` / `_WHERE` | *(empty)* | Default query and place for an `adzuna:<country>` saved search |
| `SOURCING_JOOBLE_API_KEY` | *(unset)* | Jooble key. A configured `jooble:` board is reported as failed without it |
| `SOURCING_JOOBLE_LOCATION` | *(empty)* | Default place for a `jooble:<keywords>` saved search |
| `SOURCING_CAREERJET_API_KEY` | *(unset)* | Careerjet v4 publisher key, used as the Basic-auth username. `SOURCING_CAREERJET_AFFID` is accepted as a fallback |
| `SOURCING_CAREERJET_USER_IP` | *(unset)* | The egress IP allowlisted in the Careerjet publisher account. Careerjet rejects calls from an unlisted IP with `403` |
| `SOURCING_CAREERJET_USER_AGENT` | `Pelagic/1.0 (+https://pelagic.app)` | User agent sent with each Careerjet call |
| `SOURCING_CAREERJET_REFERER` | *(unset)* | The publisher page URL registered with Careerjet, sent as the `Referer` header |
| `SOURCING_CAREERJET_LOCALE` / `_KEYWORDS` / `_LOCATION` | `en_GB` / *(empty)* / *(empty)* | Defaults for a `careerjet:<locale>` saved search |
| `SAVED_SEARCH_DIGEST_ENABLED` | `false` | Run the daily saved-search email. Off by default so a local checkout pointed at real SMTP cannot email people |
| `SAVED_SEARCH_DIGEST_CRON` | `0 30 7 * * *` | Digest schedule in UTC. One email per account, and only when a search has new roles |
| `AUTOMATION_DAILY_LIMIT` | `22` | Per-day send ceiling. Pro is 600/month because 22 × 28 = 616, enough for the shortest month |
| `AUTOMATION_MIN_OVERALL` | `70` | Only roles scored at or above this enter the automation queue |
| `AUTOMATION_TICK_MS` | `60000` | Sweep interval |
| `AUTOMATION_SCHEDULER_ENABLED` | `true` | Run the automation sweep in the background |
| `AUTOMATION_ALLOW_UNATTENDED` | `false` | Launch stance. While false, every packet waits behind the review gate and the API refuses a request that turns it off |
| `STRIPE_SECRET_KEY` | *(unset)* | Server-side Stripe key. Never expose it to the browser |
| `STRIPE_WEBHOOK_SECRET` | *(unset)* | Signing secret for `/api/billing/webhook` |
| `STRIPE_STARTER_MONTHLY_PRICE_ID` | *(unset)* | Stripe price for Starter monthly |
| `STRIPE_STARTER_ANNUAL_PRICE_ID` | *(unset)* | Stripe price for Starter annual |
| `STRIPE_PRO_MONTHLY_PRICE_ID` | *(unset)* | Stripe price for Pro monthly |
| `STRIPE_PRO_ANNUAL_PRICE_ID` | *(unset)* | Stripe price for Pro annual |
| `VITE_API_URL` | *(empty)* | Frontend → API origin. Empty means same origin |
| `VITE_BACKEND_URL` | `http://localhost:8080` | Dev-server proxy target |
| `VITE_POSTHOG_KEY` | *(unset)* | PostHog Cloud project key. Empty disables analytics |
| `VITE_POSTHOG_HOST` | `https://us.i.posthog.com` | PostHog ingestion host; use `https://eu.i.posthog.com` for EU |

### Product analytics and legal drafts

Set `VITE_POSTHOG_KEY` to enable a small PostHog Cloud funnel: page views,
sign-up completion, evaluation completion, resume edits, AI suggestion feedback,
tracker saves, sourcing runs and checkout starts. Vite inlines `VITE_*` values at
build time, so the single-image Docker build needs them as build args:

```powershell
docker build --build-arg VITE_POSTHOG_KEY="phc_..." -t pelagic .
```

Setting the key only on the running container does nothing. The wrapper in
`src/lib/analytics.ts` sends only
product facts and an anonymous browser id; it never sends resume text, job
descriptions, names or email addresses. With the key empty, no events are sent
and no analytics id is stored. The backend CSP allows `https://*.posthog.com`;
add a custom or self-hosted origin to `connect-src` in `SecurityConfig.java`.

`/privacy`, `/terms` and `/dpa` are generic drafts with bracketed placeholders.
They are deliberately marked as requiring legal review; replace the entity,
jurisdiction, contact, refund and controller/processor placeholders and have
counsel review them before publishing. The web footer and the extension popup
both link to all three pages.

### Email delivery (required in production)

During development verification codes are written to the server console, which
is why you can sign up locally with no mail server. That is not usable by real
people, so a deployed instance with no mail path cannot let anyone finish
registering — which is why the production startup checks refuse to boot without
one. There are two production paths: a hosted provider (SendGrid or Postmark,
recommended) or SMTP.

```powershell
# SendGrid
$env:MAIL_PROVIDER='sendgrid'
$env:SENDGRID_API_KEY='SG....'
$env:MAIL_FROM='no-reply@your-domain.example'

# or Postmark
$env:MAIL_PROVIDER='postmark'
$env:POSTMARK_SERVER_TOKEN='....'
$env:MAIL_FROM='no-reply@your-domain.example'
```

The provider is chosen explicitly, or detected from whichever credential is
present when `MAIL_PROVIDER` is empty. An explicit provider with a missing
credential falls back to SMTP or the console; the production guard refuses a
console-only deployment. A provider failure is logged without the code, exactly
as an SMTP failure is.

#### DNS for a hosted provider

Publish and verify these records for the sending domain before switching live
traffic. The exact DKIM selector and values come from the provider dashboard;
SendGrid's SPF include is `sendgrid.net`, while Postmark publishes its own
records.

| Record | Host | Value |
| --- | --- | --- |
| SPF | `@` | `v=spf1 include:sendgrid.net ~all` (or the Postmark equivalent) |
| DKIM | `<selector>._domainkey` | The provider's public key |
| DMARC | `_dmarc` | `v=DMARC1; p=quarantine; rua=mailto:dmarc@your-domain.example` |

Start DMARC at `p=none` while reading reports, then move to `quarantine`. A
missing or wrong DKIM record is the usual reason a verification code lands in
spam even though the API accepted it.

Sending does **not** fall back to the console if the mail server errors. It used to,
and the fallback printed the live code into the server log — so a mail outage, a
rotated app password or a rate limit turned every in-flight signup and password
reset into a working account-takeover for anyone who could read a log. A failed send
is now reported without the code, and the person asks for another. The console
channel remains for the case it was written for — no mail server at all — which the
production checks refuse to allow.

Codes are never stored as entered: only a keyed hash is written to the database,
so a leaked dump does not hand over pending signups.

#### Sending through Gmail

Gmail refuses an ordinary account password. It needs an *app password*, which is
only available once 2-step verification is switched on — create one at
<https://myaccount.google.com/apppasswords>:

```powershell
$env:SPRING_MAIL_HOST='smtp.gmail.com'
$env:SPRING_MAIL_PORT='587'
$env:SPRING_MAIL_USERNAME='you@gmail.com'
$env:SPRING_MAIL_PASSWORD='<the 16-character app password>'
```

`MAIL_FROM` then defaults to `SPRING_MAIL_USERNAME`, because Gmail rejects a From
address that does not belong to the account sending it.

To prove delivery works without a real mailbox, `tools/mock-smtp-server.cjs` is a
throwaway SMTP server: start it, point `SPRING_MAIL_HOST` at `127.0.0.1:2525`,
and every message it accepts is written to `smtp-mailbox.txt`.

### Who can sign up

Sign-up is deliberately narrow, to make bulk or throwaway registrations harder:

- **An allow-list of domains.** `SIGNUP_ALLOWED_DOMAINS` defaults to Gmail, so
  `someone@example.com` is refused with "Sign-up is limited to Gmail addresses".
  Set it to an empty value to accept any domain, or list several separated by
  commas.
- **The domain has to be able to receive mail.** With `SIGNUP_VERIFY_MX` on, DNS
  must have MX — or fall back to A — records for the domain, which refuses
  invented domains and typos like `gmail.co`. If DNS cannot be reached at all the
  address is *allowed* and the verification code becomes the gate, so a resolver
  being down never blocks a real person.
- **One account per mailbox, not per spelling.** Gmail ignores dots in the local
  part and treats everything after a `+` as a tag, and `googlemail.com` is the
  same service, so `j.doe+news@gmail.com` and `jdoe@gmail.com` are one inbox.
  They therefore map to one account, and any spelling of the address signs in to
  it, rather than letting one person hold several accounts.

Only the last rule proves anything on its own: no check at sign-up can tell
whether a particular Gmail inbox exists. The verification code is what proves the
mailbox is real and reachable — the rules above just make fraud expensive instead
of free.

### AI editing with a free provider (optional)

The opt-in **AI edit** and **Suggestions** buttons send their request to whatever
endpoint `OPENAI_BASE_URL` names, in the OpenAI chat-completions shape. That
shape is widely spoken, so free and local providers work without code changes:

```powershell
# Groq — free tier, needs a free account and a key
$env:OPENAI_BASE_URL='https://api.groq.com/openai/v1'
$env:OPENAI_API_KEY='gsk_...'
$env:OPENAI_MODEL='openai/gpt-oss-120b'

# Ollama — fully local, free, no account and no key
$env:OPENAI_BASE_URL='http://localhost:11434/v1'
$env:OPENAI_MODEL='llama3.2'
```

OpenRouter (`https://openrouter.ai/api/v1`), Gemini
(`https://generativelanguage.googleapis.com/v1beta/openai`) and Cerebras
(`https://api.cerebras.ai/v1`) work the same way.

Model ids change, so ask the provider which ones it serves rather than trusting a
name from a guide:

```powershell
curl.exe -s "$env:OPENAI_BASE_URL/models" -H "Authorization: Bearer $env:OPENAI_API_KEY"
```

Ollama needs no key: when `OPENAI_API_KEY` is empty the backend simply omits the
`Authorization` header. `GET /api/config` reports the live mode as `aiEditor`,
and the Evaluate page disables both buttons when nothing is configured instead of
offering a button that can only fail.

**No key at all?** `tools/mock-openai-server.cjs` is a throwaway
OpenAI-compatible server that answers with a canned edit, so the wiring can be
exercised end to end without an account:

```powershell
node tools/mock-openai-server.cjs   # http://127.0.0.1:8787/v1
# then start the backend with OPENAI_BASE_URL=http://127.0.0.1:8787/v1 and no key
```

It is a plumbing test, not a model: it reads nothing and improves nothing.

**The model's answer is checked, not trusted.** It is asked to return the resume
unchanged and to put every addition in `[square brackets]`. `ResumeEditGuard`
then strips markdown, sets the bracketed spans aside, and requires everything
left over to be built from words the resume already used — with none of them
missing. A draft that reworded the resume, or added a sentence outside the
brackets, is thrown away and the endpoint answers with the deterministic editor's
work instead, marked `fallback: true` with a `note`. The panel retitles itself to
match. The rule is what makes the panel's "Insertions marked in [brackets]" line
true rather than aspirational; `ResumeEditGuardTest` pins the cases.

### Consented resume corpus and keyword evidence (optional)

The corpus is **off by default**, and it is **opt-in per submission**. The
Evaluate page shows a checkbox only when the backend has a valid
`TRAINING_CORPUS_KEY`; leaving it unticked evaluates the resume exactly as
before and writes nothing. The API field is `consentToTraining`, false unless
the caller sends `true`. Storage is also account-linked: an unauthenticated API
caller can still evaluate, but it cannot opt in, because there would be no
account whose deletion could remove the sample.

When storage is enabled, a consented evaluation writes two streams under
`TRAINING_CORPUS_DIR`:

- `resumes-YYYY-MM/<subject-hash>-<sample-id>.jsonl.enc` — the raw resume text,
  encrypted with AES-256-GCM. Each file is an envelope with a fresh 96-bit IV
  and a 128-bit tag.
- `keyword-observations-YYYY-MM/<subject-hash>-<sample-id>.jsonl` —
  de-identified rows containing the keyword, its matched/partial/missing
  status, the report score, coarse posting context, and a SHA-256 hash of the
  resume. **No resume text is in this file.**

A consented report also carries `consentToTraining: true`. When a tracked role
using that report moves to `INTERVIEWING` or `OFFER`, `TrackedJobService` appends
a separate outcome row for each keyword, labelled with the outcome and using a
fresh sample id. Outcome rows never enter the score-lift calculation; they are
exposed alongside it as `outcomeSamples`, `outcomeMatched`, `outcomeMissing` and
`outcomeMatchedRate`. That is the feedback path from real candidate progress back
to de-identified keywords, and it stays advisory: the deterministic score and
the evidence gate remain authoritative.

**AI suggestion feedback.** After an AI edit, the panel can optionally record
what the person did with each `VERIFIED` or `SUGGESTED` term. The checkbox is
shown only when encrypted corpus storage is configured, and the backend writes
nothing unless the request carries `consentToTraining: true`. The authenticated
`POST /api/edit-resume/feedback` endpoint accepts `ACCEPTED`, `REJECTED`, or
`EDITED` and stores one row per reviewed term under
`suggestion-feedback-YYYY-MM/<subject-hash>-<feedback-id>.jsonl`. A row carries
the consent version, keyword, tier, sample size, observed lift, matched/missing
counts, and coarse posting context (title, company, domain, seniority). This stream is deliberately
separate from `keyword-observations` and is never read by
`KeywordEffectivenessService`: accepting a suggestion is not measured score lift,
and the deterministic score and evidence gate remain authoritative. Feedback
files use the same account subject hash as the rest of the corpus, so an email
change renames them and an account deletion removes them. The web client also
emits count-only analytics events (`suggestion_feedback` and
`suggestion_feedback_failed`); keyword text is never sent to analytics.

Summarise that stream without decrypting anything:

```powershell
npm run feedback:summary
npm run feedback:summary -- --json
```

The tool reads only `suggestion-feedback-*` directories, applies the same
retention window, and reports accept, edit and reject rates per term and tier.
It prints to stdout and writes nothing. It is advisory: the rows never feed the
score, the evidence gate or `ml/`. Point it at another deployment with
`--dir <path>` or `TRAINING_CORPUS_DIR`.

The directory is outside the web root. On POSIX filesystems it is narrowed to
`rwx------` / `rw-------`; on Windows the ACL is narrowed to the service
account where the filesystem supports it. The store fails closed: if the key is
missing or invalid, it disables storage rather than writing plaintext. A write
failure is logged and the evaluation still returns.

Retention is 365 days by default. Older observations are ignored by the
analysis, and monthly files whose month is entirely past the cutoff are deleted
when the next sample is written. Rotating the key makes existing encrypted
samples unreadable; export them before rotating. Deleting an account also
deletes every corpus file whose name carries that account's one-way hash; the
email itself is never stored in the corpus.

One account cannot fill the disk: it may hold at most 500 encrypted samples and
500 feedback files by default. The store counts files by the subject hash in
their names, refuses the write past the ceiling, and logs the refusal; other
accounts are unaffected. `TRAINING_CORPUS_MAX_SAMPLES` and
`TRAINING_CORPUS_MAX_FEEDBACK_FILES` change the ceilings, and a value of zero
means unlimited. The same per-account ceiling bounds keyword-outcome files.

**The AI action gate.** `KeywordEffectivenessService` compares the mean report
score when a term is matched with the mean when it is missing. The gate has four
outcomes. `MATCHED` is resolved by the report before the editor is called; the
other three are returned by `/api/edit-resume`:

| Tier | Condition | What the editor does |
| --- | --- | --- |
| `MATCHED` | The exact term is already in the resume | Nothing; the deterministic scorer already gives it full credit |
| `VERIFIED` | `KEYWORD_MIN_SAMPLES` observations, at least `KEYWORD_MIN_GROUP` matched and missing examples, and lift ≥ `KEYWORD_MIN_LIFT` | Sends the term to the model; the panel labels it a high-impact addition with its historical lift |
| `SUGGESTED` | Fewer than `KEYWORD_MIN_SAMPLES` observations, but the report found adjacent evidence (`PARTIAL`) | Sends the term to the model as an experimental, unvalidated suggestion; score impact is zero |
| `OMITTED` | No adjacent evidence, or enough samples but the group/lift thresholds fail | Not sent to the model and not listed as a suggestion |

The request carries `missingSkills` and `partialSkills` from the evaluation
report. A `partialSkills` term is the report's `PARTIAL` state: a family cousin
is present, so an edit can be attached to work the resume already shows. A
`missingSkills` term has no such support and is omitted rather than guessed at.
Only `VERIFIED` and `SUGGESTED` terms are sent to the model. `OMITTED` terms are
returned in the response metadata for transparency, but the web client does not
list them.

The deterministic score does not move when a draft is produced. `VERIFIED`
terms carry a historical lift in the response metadata, but the report changes
only after the user applies the edited resume and evaluates it again. A
`SUGGESTED` term always reports `scoreImpact: 0`. If no term reaches the
suggested or verified tier, the model is not called: the endpoint returns the
deterministic editor's work with `fallback: true` and a note explaining why.
Correlation is not causation; `VERIFIED` means "enough evidence to use", not a
guarantee that adding the term improves a particular score.

The cold-start tier is what avoids the bootstrap paradox. Treating zero samples
as negative proof would lock every AI edit on day one; `SUGGESTED` keeps the
feature useful without pretending the suggestion is statistically proven. No
O*NET/ESCO or curated baseline weights are seeded: the cold-start path is
explicitly unvalidated, and no `is_baseline` records are created.

The de-identified observations can be analysed offline without decrypting any
resume:

```powershell
npm run ml:keywords
```

That writes `ml/models/keyword-effectiveness.json` (ignored by git) with the
same per-term statistics and a small logistic-regression baseline over keyword
presence. The production gate remains the deterministic statistical check; the
offline model is for analysis and comparison, not an automatic replacement.

### Social sign-in (optional)

No provider secrets are stored in the repository. To enable Google and/or GitHub
sign-in, set these environment variables — Spring Boot then registers the
built-in provider defaults:

```
SPRING_SECURITY_OAUTH2_CLIENT_REGISTRATION_GOOGLE_CLIENT_ID
SPRING_SECURITY_OAUTH2_CLIENT_REGISTRATION_GOOGLE_CLIENT_SECRET
SPRING_SECURITY_OAUTH2_CLIENT_REGISTRATION_GITHUB_CLIENT_ID
SPRING_SECURITY_OAUTH2_CLIENT_REGISTRATION_GITHUB_CLIENT_SECRET
```

Register these redirect URIs with each provider:

- Google → `{backend}/login/oauth2/code/google`
- GitHub → `{backend}/login/oauth2/code/github`

`GET /api/config` reports which providers are live; the login page only shows
buttons for providers that are actually configured.

---

## Build

```powershell
npm run build                     # -> dist/  (static site)

cd java-backend
.\mvnw.cmd clean package          # -> target/job-agentic-backend-1.0.0.jar
```

Run the packaged backend:

```powershell
java -jar java-backend\target\job-agentic-backend-1.0.0.jar
```

### Page weight

The first visit downloads only the shell: React and the router in one
fingerprinted vendor chunk, and the home page in the entry chunk. Every other
route is a separate chunk fetched when it is opened, so the account and
automation pages no longer sit in the critical path of the home page. When you
add a page, import it with `lazy(() => import(...))` in `src/App.tsx` rather than
a static import, and add a route-level test if it has a hash link.

Fonts are self-hosted from `public/fonts` and declared in `src/fonts.css`
(Latin and Latin-ext only, SIL Open Font License). There is no request to
Google Fonts: the old stylesheet was render-blocking and added two origins to
first paint. `Source Sans 3` is a variable font, so one file covers 200-900.

The API serves `/assets/**` with a one-year immutable cache because Vite
fingerprints those names (`StaticAssetCacheConfig`). `index.html` and stable
font names get shorter or no caching, so a deploy still reaches a returning
browser.

## Deploy

There is a `Dockerfile` that builds the site and the API into a single image and
serves both from one origin, so there is no CORS to configure and no pair of
builds to keep in step.

Copy `.env.production.example` to `.env.production`, fill in the values, and run
the preflight. `PRODUCTION-READINESS.md` has the full runbook, including
PostgreSQL, mail DNS, Stripe prices, and the smoke test.

```powershell
npm run check:production-env -- .env.production

docker build --build-arg VITE_POSTHOG_KEY="phc_..." -t pelagic .
docker run --rm -p 8080:8080 --env-file .env.production pelagic
```

`VITE_*` values are compiled into the site, so they belong on `docker build`,
not on `docker run`. Omit `VITE_POSTHOG_KEY` to leave analytics off.

The image starts with `SPRING_PROFILES_ACTIVE=prod`, so the checks below run
before it will accept traffic. It also declares a `HEALTHCHECK` against
`/api/health`, which most platforms pick up on their own.

`/api/health` is liveness. `/api/health/ready` also checks the database and
returns `503` when it is unreachable. Use the liveness path for the platform
health check and the readiness path for an external uptime monitor.

After a deploy, run the read-only smoke test:

```powershell
npm run smoke:deploy -- https://<domain>
```

Set `SMOKE_EMAIL` and `SMOKE_PASSWORD` to include the authenticated checks. The
full runbooks are in [`PRODUCTION-READINESS.md`](PRODUCTION-READINESS.md),
[`BACKUP-RESTORE.md`](BACKUP-RESTORE.md), and
[`MONITORING.md`](MONITORING.md).

The same thing with Compose, database included:

```powershell
$env:JWT_SECRET = "<48 random characters>"
docker compose --profile full up -d --build
```

If you would rather split the two — `dist/` on a static host, the jar on a Java
host — set `VITE_API_URL` to the API origin at build time and add the site's
origin to `APP_ALLOWED_ORIGINS`. Configure a SPA rewrite on the static host so
deep links reach `index.html`.

Behind a reverse proxy the backend already trusts `X-Forwarded-*` headers.

---

## Your next steps

Each of these is a decision only you can make, and each is cheap now and
expensive later. None of it blocks local development. All of it blocks other
people using the product for real.

**1. Make verification emails actually send.** Until a mail server is configured,
accounts get created and nobody can confirm one, so the product is unusable by
anyone but you. Create a Gmail app password — Google refuses an ordinary account
password, and it needs 2-step verification switched on
(<https://myaccount.google.com/apppasswords>) — then set `SPRING_MAIL_HOST`,
`SPRING_MAIL_PORT`, `SPRING_MAIL_USERNAME` and `SPRING_MAIL_PASSWORD`. `MAIL_FROM`
follows the username automatically. Recipe:
[Sending through Gmail](#sending-through-gmail).

**2. Decide who may sign up.** The default is Gmail addresses only, which is what
was asked for. To accept any real mailbox instead, set `SIGNUP_ALLOWED_DOMAINS=`
(empty) — the undeliverable-domain check and the verification code still do the
work. See [Who can sign up](#who-can-sign-up).

**3. Replace `JWT_SECRET`.** The committed value is public, so anyone holding the
source can mint a token for any account until you change it. Generate a private
value of at least 32 bytes:

```powershell
-join ((48..57)+(65..90)+(97..122) | Get-Random -Count 48 | ForEach-Object {[char]$_})
```

The local `java-backend/.env` already has a generated 32-byte key in it, so
development no longer runs on the committed placeholder. That file is local: the
**deployed** instance needs its own value in the host's environment, and it should
be a different one. A secret shared between your laptop and a live deployment is
not a secret.

It also keys the stored verification-code hashes, so rotating it invalidates any
code that is in flight and signs every session out — which is the point of having
it.

**4. Move off the H2 file to PostgreSQL.** Set `SPRING_DATASOURCE_URL`,
`SPRING_DATASOURCE_USERNAME` and `SPRING_DATASOURCE_PASSWORD`. Container hosts
usually replace the filesystem on redeploy, taking every account with it — which
is why the production checks refuse to boot on H2.

**5. Point it at its real address, over HTTPS.** `APP_FRONTEND_URL` and
`APP_ALLOWED_ORIGINS`. The startup checks warn while these still say localhost.

**6. Turn on `prod`.** `SPRING_PROFILES_ACTIVE=prod` is what turns all of the
above from something you have to remember into something enforced at startup. The
checks are in [Before you ship](#before-you-ship) and the commands are in
[Deploy](#deploy).

**7. Keep the code private, and give users the documentation.** This repository
already exists; decide deliberately who can see `README.md` — this file — and
hand out [`docs/`](docs/README.md) instead. The docs are plain Markdown, so
wherever you host them, make sure that is the link people get. The launch plan
and production audit (`LAUNCH-PLAN.md`, `PRODUCTION-READINESS.md`) are internal
and must stay out of any public copy.

**8. Back up the database.** The accounts are the only thing in this product that
is not reproducible. Whatever else you skip, do not skip this.

**9. Then the optional decisions.** Social sign-in stays hidden until OAuth client
credentials are configured. `AI edit` and `Suggestions` stay disabled until a
model key is set — see
[AI editing with a free provider](#ai-editing-with-a-free-provider-optional);
leaving them off is a perfectly reasonable choice, since the deterministic editor
still works. The cross-encoder sidecar is also optional and advisory; it is off
unless `RERANKER_ENABLED=true` and a trained checkpoint is running. Billing is
optional too: Stripe Checkout is wired in, but the pricing page reports billing
as disconnected until the secret key, webhook secret and all four price IDs are
set. Until then, Starter and Pro are real entitlements granted with
`tools/set-plan.ps1`; no checkout is shown that would fail.

---

## Before you ship

`SPRING_PROFILES_ACTIVE=prod` makes the backend check its own configuration at
startup and **refuse to run** rather than fail quietly later. Each check exists
because the alternative is silent and expensive:

| Check | Why refusing is the right call |
| --- | --- |
| `JWT_SECRET` is not the committed placeholder and is ≥ 32 bytes | Otherwise anyone holding the source can mint a token for any account |
| A mail server is configured | Otherwise no real user can verify, so signup is broken for everyone |
| The datasource is not the embedded H2 file | Container hosts usually replace the filesystem on redeploy, taking the accounts with it |

It also warns when `APP_ALLOWED_ORIGINS`/`APP_FRONTEND_URL` still point at
localhost. `APP_ALLOW_UNSAFE_PRODUCTION=true` downgrades the checks to warnings
for the rare case where you know better — the Compose demo stack sets it because
that stack deliberately has no mail server.

- [ ] `npm run check:production-env -- .env.production` prints `PASS` (see
      `PRODUCTION-READINESS.md` for the full runbook)
- [ ] `JWT_SECRET` set to a private random value of at least 32 bytes
- [ ] `SPRING_DATASOURCE_*` pointed at PostgreSQL, not the H2 file
- [ ] `MAIL_PROVIDER` with SendGrid/Postmark credentials, or `SPRING_MAIL_*` configured - see [Email delivery](#email-delivery-required-in-production) - or accept that nobody can verify
- [ ] `SIGNUP_ALLOWED_DOMAINS` left Gmail-only, or widened deliberately
- [ ] `SOURCING_BOARDS` reviewed for the employers you actually want; a keyed Adzuna, Jooble, or Careerjet board has its matching credential; the refresh scheduler is single-instance
- [ ] `APP_FRONTEND_URL` and `APP_ALLOWED_ORIGINS` set to the real domain
- [ ] Served over HTTPS (`server.forward-headers-strategy` is already set)
- [ ] `/api/health` answers from the deployed host, and `/api/health/ready` reports `"database":"up"`
- [ ] `npm run smoke:deploy -- https://<domain>` prints `PASS`
- [ ] `npm run backup:drill` passes locally, and a production restore has been timed
- [ ] An external uptime monitor checks `/api/health/ready` and alerts you

---

## Tests

```powershell
cd java-backend
.\mvnw.cmd test
```

Tests run against an in-memory database (`@ActiveProfiles("test")`) so they
never touch your development data. They cover the resume editor, DOCX
generation, security/authorization, the account API (rename, change password,
delete), the tracker (saving a role before and after it is scored, refresh
rather than duplicate, pipeline moves, cross-account isolation, that
deleting an account takes its saved roles with it, and that a batch import keeps
source, easy apply and posted date while isolating a malformed row), the optional reranker
sidecar (disabled, a successful signal, malformed replies, and the size guard),
the sourcing feed (provider
fixtures, upsert/dedupe/deactivate, save-without-resume, a bounded match that
saves only at or above the threshold, a cross-family title skipped with its
score and a reason, remembered skips, re-scoring only skips, and auth on the
whole subtree), the cover letter and the
interview questions (that the letter quotes the resume rather than paraphrasing
it, that unsupported requirements are reported but never claimed, that an
unknown name becomes a visible fill-in rather than a plausible-looking wrong one,
that the questions carry the report's own covered/open judgement, and that the
same report always produces the same letter), the AI editor's provider
wiring — request shape, header handling and reply parsing, checked against a
loopback HTTP server so no key is needed — the production startup checks, the
auth rate limiter, the sign-up rules (allowed domains, undeliverable domains,
and one account per mailbox however the address is spelled), the full auth
flow (register → verify → JWT → protected endpoint), password recovery (that a
wrong, expired or already-spent code changes nothing, that the reply never
reveals whether an address has an account here, that an OAuth-only account is
told so instead of being sent a code, and that completing a reset retires every
token issued before it), and that the API authenticates from the token alone —
a session left behind by an earlier call cannot stand in for one.

Some of the suite exists to hold a specific bug shut, and those are named for the
failure rather than the feature: a missing parameter answered as a 500, an
oversized body read before it was refused, an unlisted origin accepted, a code
written to the log when the mail server refused, an upload trusted on its file
extension, and a resume name with `../` in it.

### Browser smoke tests

```powershell
npm run test:e2e
```

Playwright builds the site, serves it with `vite preview` on `127.0.0.1:4173`,
and checks the public navigation that has broken before: About and DPA from the
footer, About from the nav, the `/about-us` alias, the mobile menu, and Method
hash links. It also checks that the About page still renders its audience cards
and FAQ, and that route-level title, description, canonical and robots metadata
are set. It runs against the production build rather than the dev server, so a
cold first navigation does not depend on Vite transforming the route graph, and
the suite covers what actually ships. It runs in CI on every push to `main` and
every pull request.

### The two scorers must agree

`ScoringParityTest` replays `tools/scoring-cases.json` through the Java scorer and
requires an exact, field-by-field match against `tools/scoring-golden.json`, which
the TypeScript scorer generates:

```powershell
npm run check:scoring-parity    # regenerate the contract from src/lib/evaluate.ts
cd java-backend; .\mvnw.cmd test -Dtest=ScoringParityTest
```

Run the generator only when the scoring behaviour is *meant* to change, then make
the Java side match. Writing this test is what found five divergences that had been
in the product all along — including a posting labelled "Mid-Senior" scoring as one
rank or another depending on Java's hash order, which means the same resume could
get a different number after a server restart.

### Dependencies and secrets

```powershell
npm run check               # build + secrets + known CVEs
npm run check:dependencies  # the Maven tree against OSV, and npm audit
npm run check:secrets       # provider keys, private keys and literal passwords in the tree
```

Both are checks, not guarantees — `check-dependencies` only knows about published
advisories, and `check-secrets` reads the working tree rather than the git history.
Anything they report that is not going to be fixed is written down in
[`ENGINEERING-REVIEW.md`](ENGINEERING-REVIEW.md) with the reason, so the next run
does not have to work it out again. The dependency check also has a narrow,
explicit allow-list keyed to an exact artifact version and advisory ID; accepted
entries are printed with their review date and reason, and any new advisory still
fails the gate. Right now it covers two unreachable `spring-webmvc 6.2.19` paths,
so `npm run check:dependencies` exits 0.

### Model harness and optional sidecar (GPU)

`ml/` is an optional experiment, not a default product dependency. The product
scores every resume with the deterministic TypeScript and Java scorers. The API
can attach an advisory second opinion from a local sidecar when it is explicitly
enabled; nothing in `ml/` is imported by the API, frontend, or extension.

The harness generates synthetic resume/posting pairs, labels them with
`src/lib/evaluate.ts` through Vite SSR, and fine-tunes a small cross-encoder
(`cross-encoder/ms-marco-MiniLM-L-6-v2`, ~22M parameters) with a regression
head. It is shaped for a 6 GB GTX 1660 Ti: fp16, batch 8, gradient accumulation
4, max length 512. It reads no customer resume, tracker row, or account data.

```powershell
npm run ml:generate   # synthetic data in ml/data/ (ignored)
npm run ml:setup      # .venv-ml with Python 3.11 + CUDA PyTorch
npm run ml:smoke      # short GPU check
npm run ml:train      # full run in ml/models/pelagic-reranker
npm run ml:evaluate   # held-out metrics
npm run ml:serve      # optional HTTP sidecar on 127.0.0.1:8090
```

The model predicts a fit score only. It does not write resume text, so it cannot
invent experience; the deterministic editor and `ResumeEditGuard` are unchanged.

The full 3-epoch run finished in about 7.4 minutes on the GTX 1660 Ti. On the
held-out test split (n=200) it reached MAE 6.60, Spearman 0.746, within-10 0.79,
and verdict accuracy 0.535; the best validation epoch reached MAE 5.44 and
Spearman 0.791. These are agreement with the deterministic scorer on synthetic
postings, not hiring quality. The 53.5% verdict agreement is the weakest number,
which is why the online path is opt-in and advisory rather than a replacement
for the deterministic score. See [`ml/README.md`](ml/README.md)
and [`ml/DATASET.md`](ml/DATASET.md) for the hardware notes, dataset card, and
the boundary against training on customer data.

#### Serve it online (opt-in)

The sidecar is a small Python HTTP service that keeps the checkpoint in memory.
It is not part of the default Docker image; run it on the host (or a private
sidecar) and point the backend at it.

```powershell
# Terminal 1: the model, on the GPU if one is available
npm run ml:serve

# Terminal 2: the backend, with the advisory signal enabled
$env:RERANKER_ENABLED='true'
$env:RERANKER_URL='http://127.0.0.1:8090'
# $env:RERANKER_TOKEN='shared-secret'   # if the sidecar is not loopback-only
.\tools\start-backend.ps1
```

The sidecar exposes `GET /health` and `POST /score`. A score request is
`{"resume": "...", "job_text": "..."}` and returns the model's 0-100 score,
verdict, model name, device, latency, and a boundary note. It binds to
`127.0.0.1:8090` by default, rejects bodies over its configured limit, and
optionally requires a bearer token. It does not log or persist request bodies
and does not train on requests.

When enabled, an evaluation response gains an optional `reranker` object, and
the report page shows **Model second opinion · experimental**. The report's
`overall` and `verdict` do not change. If the sidecar is off, unreachable,
slow, or malformed, the field is omitted and the deterministic report is
returned unchanged.

#### Container (optional)

The sidecar also has a separate container image; the main app image is still the
single-origin site + API. The checkpoint is mounted, not baked in.

```powershell
# CPU
docker compose --profile reranker up -d --build reranker

# GPU (GTX 1660 Ti)
docker compose -f docker-compose.yml -f docker-compose.reranker-gpu.yml --profile reranker up -d --build reranker
```

Set `RERANKER_TOKEN` to the same value for the sidecar and the app. The sidecar
publishes on `127.0.0.1:8090` by default; `RERANKER_PORT` changes the host port.
To run the full app with the sidecar:

```powershell
$env:RERANKER_ENABLED='true'
$env:RERANKER_TOKEN='shared-secret'
docker compose --profile full --profile reranker up -d --build
```

See [`ml/README.md`](ml/README.md) for the GPU requirements and the mount
details.

---

## Pages

| Route | What it is | Sign-in |
| --- | --- | --- |
| `/` | Home — hero, the three method points, field-note teasers, and the demo role feed | — |
| `/jobs` | Job search — live public postings, query/location/work-mode filters, details, save-to-tracker, and a bounded match run; `/sourcing` redirects here | required |
| `/jobs/import` | Import roles — CSV/JSON list import, column detection, preview, source and easy-apply labels | required |
| `/role-library` | Role library — six bundled postings scored against one sample resume, with axes and gaps | — |
| `/method` | Method — the four stages, the axis weights, and a worked example computed live in the page | — |
| `/anatomy` | Score anatomy — a live specimen selector that opens the axis arithmetic, evidence quotes, and gaps for all six bundled postings | — |
| `/field-guide` | Field guide — an interactive pre-flight checklist, three questions to ask a score, translated fit bands, and limits | — |
| `/about` | About — why the product exists, who it is for, the five rules it keeps, the name, the build, the FAQ, and the guardrails; `/about-us` redirects here | — |
| `/pricing` | Pricing — monthly/annual toggle, capability comparison, FAQ | — |
| `/evaluate` | Workspace — score a resume against a posting | required |
| `/tracker` | Tracker — saved roles, search, list and board views, the report behind each, applied dates, notes, and where it stands | required |
| `/report` | The full report for the last evaluation, or a saved one at `/report?id=N` | required |
| `/account` | Profile, email change, resume versions, application answers, password, session, data export, analytics choice, delete account | required |
| `/login`, `/verify`, `/reset`, `/auth/callback` | Sign-in, emailed code, choosing a new password, OAuth return | — |

The role library, home page, method page, score anatomy and field guide score
their sample resume **in the browser** so the lists render instantly; the
workspace posts the same input to `/api/evaluate`. The two scorers are the same model — `src/lib/evaluate.ts` and
`java-backend/…/service/EvaluationService.java` — and are kept deliberately
identical, rounding included, so one resume–posting pair gives the same number
whichever side computes it.

The library scores the bundled sample resume, so its figures are the sample's,
not the visitor's. Saving a role from it therefore stores the posting and the
attribution (`source=LIBRARY`) but **not** the report: the tracker shows the role
unscored until it is evaluated against the visitor's own resume. A saved sample
score would be a number nobody earned.

The profile controls on `/account` are backed by seven authenticated endpoints.
Each acts on the email in the caller's own token, never on one supplied in the
request body:

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/auth/me` | The signed-in profile; never includes the hash |
| `PUT` | `/api/auth/profile` | Rename the account |
| `POST` | `/api/auth/password` | Change password — needs the current one, is refused for OAuth-only accounts, and returns a replacement token |
| `POST` | `/api/auth/email/change` | Send a code to a proposed address; the current address stays active |
| `POST` | `/api/auth/email/change/confirm` | Spend the code, move the account, return a replacement token |
| `DELETE` | `/api/auth/email/change` | Drop the pending change without touching the current address |
| `DELETE` | `/api/auth/account` | Delete the account — typed email, plus the password when the account has one |

These endpoints are listed in `SECURED_ENDPOINTS` **before** the public
`/api/auth/**` rule in `SecurityConfig`; `authorizeHttpRequests` matches in
order and stops at the first match, so the ordering is what secures them.

`POST /api/auth/password` is the reason the account page does not sign you out
of the browser you are using. Changing a password retires the token the request
arrived on, so the response carries a freshly signed one and the page stores it;
without that step the change would look like a bug.

An email change works the same way, with one extra rule: the proposed address
does not replace the current one until a code sent **to that new inbox** is
confirmed. A typo costs one ignored email rather than the account. An existing
account is not constrained by the sign-up allow-list, but the new domain still
has to be able to receive mail. Confirmation bumps `token_version`, re-signs the
browser, renames the account's encrypted corpus files to the new one-way hash,
and sends a notice to the old address.
The pending address and its keyed code hash live in `V14__email_change.sql`; the
old address is authoritative until the code is spent.

### Password recovery

Two public endpoints, because they are reached by someone who cannot sign in:

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/api/auth/forgot-password` | Issue a reset code to the address, if there is an account |
| `POST` | `/api/auth/reset-password` | Spend the code, set the new password, return a token |

Four decisions shape them.

**The reply never says whether an address has an account here.** Both unknown
addresses and real ones get the same 200 and the same sentence, and
`reset-password` gives one message for a wrong code, an expired code and an
address that does not exist. Anything more specific turns the endpoint into a way
to ask who is registered.

**The code is separate from the signup code.** They are different grants — one
confirms a new address, the other takes over an existing account — so they have
their own columns (`password_reset_code`, `password_reset_expiry`) rather than
sharing the signup pair. Both are stored as a keyed hash and expire after ten
minutes, and the reset code is single-use: it is cleared the moment it is spent.

**An OAuth-only account is told there is no password to reset.** The alternative
is a code that cannot be used. The mailbox owner is the only one who sees that
email, so it leaks nothing.

**A reset ends the sessions that were open before it.** Each token carries a
`ver` claim and each account has a `token_version` column; a token whose version
is stale is ignored, and setting a password bumps the column. That is what makes
"I changed my password" mean the person holding the old one is out, rather than
signed in until the token would have expired anyway — and it is why the API had
to be made properly stateless, since an authenticated *session* has no version to
compare and would have survived the change. `SecurityConfig` therefore runs two
filter chains: `/api/**` is `STATELESS`, and everything else keeps the short-lived
session the OAuth2 handshake needs to carry its authorization request.

Tokens signed before the claim existed read as version 0, which is what those
accounts' rows hold, so upgrading signs nobody out.

### The tracker

`/tracker` keeps the roles you are pursuing and the report behind each one, so a
saved evaluation outlives the browser tab it was made in. Seven authenticated
endpoints back it, all scoped to the email on the caller's token — an id in a URL
can only ever reach your own rows:

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/tracker` | Every saved role, most recently changed first |
| `POST` | `/api/tracker` | Save a role, or refresh the one already saved for that posting |
| `POST` | `/api/tracker/import` | Save up to 200 rows from a list or a captured page; reports per-row failures |
| `GET` | `/api/tracker/{id}` | One role in full: the posting text and the stored report |
| `GET` | `/api/tracker/{id}/events` | What happened to it and when, oldest first |
| `PATCH` | `/api/tracker/{id}` | Move it along the pipeline; set or clear its note |
| `DELETE` | `/api/tracker/{id}` | Remove it |

Here the whole subtree is listed in `SECURED_ENDPOINTS` (`/api/tracker/**`)
rather than one path per route — it is all private, so there is nothing to get
the ordering wrong on.

Five decisions are worth knowing:

- **The report is stored as opaque JSON**, exactly as the client sent it. This is
  history, and history has to outlive the shape it was written in: if the report
  gains a field, rows saved before that still read back as they were.
- **`POST` is an upsert.** It matches on the job link when there is one and on
  title + company otherwise, so re-scoring a role after editing the resume
  refreshes one row instead of piling up near-duplicates.
- **Import is per row, not per batch.** `/api/tracker/import` calls the same
  save path as a single role, so the 500-role cap, URL deduplication, and source
  validation still apply. A malformed row is reported in `errors`; it does not
  roll back the other rows. The batch is capped at 200.
- **The resume text is not part of a tracked role.** A row keeps the posting and
  the report; producing a new report means handing the resume over again. The
  account can hold resume versions separately, in `V6__resumes.sql`.
- **A role carries its own history.** `V5__tracked_job_events.sql` adds a row per
  event — saved, moved — written in the same transaction as the change it
  records, so the log and the row cannot tell different stories. It also adds
  `applied_at`, stamped on the move into APPLIED. That column exists because
  `updated_at` moves for reasons that have nothing to do with the pipeline
  (editing a note, re-scoring), so it could never answer "how long has this been
  waiting" — and that date is what the plan below is built on.

Deleting an account removes its saved roles through the foreign key's
`ON DELETE CASCADE` in `V3__create_tracked_jobs.sql`, not through application
code that a future endpoint could forget to call. A role's history goes the same
way, through `tracked_job_events`' own cascade in `V5`.

### The resume on the account

`V6__resumes.sql` puts the resume on the account, which is what lets an agent
act while the browser is closed. It is a version log rather than a single
document: a save writes a row, the newest row is the current resume, and a save
whose text hash matches the current row returns that row instead of inventing a
version. The account keeps the newest twenty. Older rows fall off, which cannot
rewrite history because an application packet freezes the text it used.

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/resumes` | Versions, newest first; the first is current |
| `POST` | `/api/resumes` | Save a version (201), or return the current one when the text is unchanged (200) |
| `GET` | `/api/resumes/{id}` | One version with its text |
| `DELETE` | `/api/resumes/{id}` | Remove a version |

The text is stored exactly as sent — no trimming, no line-ending rewriting —
because it is the document the person owns. `content_hash` is the SHA-256 of
those bytes, so the same resume can be recognised across saves and named again
in an application record later. The whole subtree is in `SECURED_ENDPOINTS`, and
the rows go with the account through `ON DELETE CASCADE`.

The Account page's **Resume** panel writes these routes: it lists versions, opens
one into the editor, saves a version (a `200` is shown as "already current"
rather than pretending a new version was written), and removes one. That is the
supply of text for sourcing and automation; it is separate from the draft the
evaluation workspace keeps in the browser.

### Terms acceptance, analytics consent and the data export

`V15__terms_acceptance.sql` adds `users.terms_version` and
`users.terms_accepted_at`. The sign-up form shows the checkbox and sends the
version it displayed; the server records the configured `TERMS_VERSION` and its
own timestamp, and refuses a stale version so an old tab cannot agree to text it
never showed. Social sign-up records the same acceptance from the "By
continuing..." line beside the provider buttons. The account page shows which
version was accepted. Accounts created before the columns existed show "not
recorded" rather than a fabricated date.

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/auth/account/export` | The caller's own data, as a JSON attachment with `Cache-Control: no-store` |

The export is assembled field by field, scoped by the caller's id, and never
includes password hashes, verification or reset codes, tokens, or another
account's rows. The encrypted consented corpus is deliberately not in the file;
the response says so. The Account page's **Your data** panel downloads it.

Product analytics is off until the visitor allows it. The prompt appears only
when `VITE_POSTHOG_KEY` is compiled in, the choice is stored separately from the
anonymous id, and declining removes the id. The account page can change the
choice later, and the privacy draft describes the same behaviour.

### Sourcing

`V10__sourcing.sql` adds a shared feed of public postings and a per-account
decision table. The split is deliberate: postings are public and identical for
every account, while "saved" and "passed over" are the customer's own.

- `sourced_jobs` - one row per provider posting, unique on `(provider,
  external_id)`. It carries company, title, location, URL, department,
  employment type, remote flag, posted date, first/last seen, a plain-text
  description and an `active` flag. A posting that leaves a board is deactivated,
  not deleted, so an old decision still has something to point at.
- `sourced_job_matches` - one row per account and posting: `SAVED` or `SKIPPED`,
  the score, the reason, and the tracker row when one was created. It cascades
  with both the account and the posting.

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/sourcing/jobs` | A page of active postings; `q`, `provider`, `location`, `workMode`, `postedWithinDays`, `page`, `limit` |
| `GET` | `/api/sourcing/jobs/{id}` | One posting with its full description and this account's decision |
| `POST` | `/api/sourcing/jobs/{id}/save` | Score against the current resume and put it in the tracker (201), or refresh the row (200) |
| `POST` | `/api/sourcing/match` | Score a bounded batch of undecided postings; save those at or above the threshold in a compatible title family |
| `POST` | `/api/sourcing/refresh` | Read every configured board now; shared lock and cooldown |
| `GET` | `/api/sourcing/status` | Boards, feed counts, this account's decisions, last refresh |

`location` is a case-insensitive contains match. `workMode` is `REMOTE`,
`HYBRID` or `ONSITE`: remote uses the stored boolean, hybrid is derived from
location text, and on-site uses the stored `remote = false`. `postedWithinDays`
filters on `postedAt` with a fallback to `firstSeenAt`, so a board that omits a
date still behaves sensibly. Each summary also carries the derived `workMode` so
the UI does not have to repeat that logic.

The providers are Greenhouse (`boards-api.greenhouse.io`), Lever
(`api.lever.co`) and Ashby (`api.ashbyhq.com`), plus the public feeds Remote OK,
Remotive and Arbeitnow. These are public board APIs, not job-board accounts: no
password or cookie is stored, and nothing here submits an application. Boards
are `provider:token` pairs such as `greenhouse:stripe` or `remoteok:all`; the
defaults are a starting set, not a recommendation.

Adzuna, Jooble and Careerjet are keyed search APIs rather than whole boards, so
each configured entry is a saved search. The token carries the search after the
provider: `adzuna:gb:software-engineer:london`,
`jooble:software-engineer:london`, or
`careerjet:en_GB:software-engineer:london`. Hyphens stand in for spaces. The
matching `SOURCING_ADZUNA_*`, `SOURCING_JOOBLE_*` or `SOURCING_CAREERJET_*`
values supply the credentials and can supply defaults when the token names only
a country or locale. Jooble and Careerjet return a snippet rather than the full
posting; that text is stored exactly as returned, so the score is only as
complete as the provider made it. A keyed board with no key is reported as a
failed board and does not stop the other boards in the refresh.

Jooble matches a place name literally, so `london` can return London, Kentucky.
Use the country when the city is ambiguous: `jooble:software-engineer:United-Kingdom`
is safer than `jooble:software-engineer:london`. Jooble returns one page (up to
20 postings) per saved search, so several saved searches are normal.

Careerjet's current API is v4 at `https://search.api.careerjet.net/v4/query`,
not the legacy `affid` endpoint. It authenticates with HTTP Basic (the API key is
the username and the password is empty), authorises the caller by IP, and
requires `user_ip`, `user_agent` and a `Referer` naming the registered publisher
page. Three settings are therefore mandatory before a Careerjet board can work:
the key, the allowlisted egress IP, and the registered referer. An unlisted IP
returns `403`; the board is reported as failed and the other boards still
refresh. Add the IP in the Careerjet publisher account, and use a stable egress
IP in production rather than a home connection that changes.

A refresh reads the providers first, then applies each board in its own
transaction. One board failing does not roll back the others, and the response
names the failures. Each board is capped at the newest
`app.sourcing.max-per-board` postings. When that cap was reached, the board is
treated as truncated and never deactivates the rows it did not return: absence
from a partial answer is not evidence that the posting closed.

The search is not US-only. `/jobs` offers region examples for the UK, EU, India,
Gulf and US, but the filter itself is still a text match against the employer's
own location field. Salaries, currency and work authorisation are shown as the
employer wrote them; the product does not convert currency or promise
sponsorship. Adzuna, Jooble and Careerjet are the keyed paths to broader
country-level coverage, and a missing key is reported rather than hidden.

Saving a role and matching both require a resume on the account, and both score
before they write: a tracker row never arrives with an unlabelled number. The API
match run defaults to 50 postings (capped at 100); the Job search page asks for 25
at a time. Both use a minimum overall of 70, the same cutoff the automation
engine uses. Roles at or above it become `SAVED` tracker rows with source
`SOURCED`, unless the posting title and every title-like line in the resume are
confidently in different families (for example product management against an
engineering resume); those are `SKIPPED` with their score and a reason instead.
Roles below the threshold get the same remembered treatment, so the next run
does not spend its budget on the same weak lead. `rescoreSkipped` clears only the
skips after a resume edit; saved decisions are never re-scored by it. A manual
**Save to tracker** bypasses the family check, because that is an explicit
choice for one role.

Two operational caveats. Manual and scheduled refreshes share one process-local
lock and a five-minute cooldown, so the scheduler is single-instance like the rest
of the deployment; a fleet would need a shared lock before every replica could
run it. And the third-party boards can be slow, rate-limited or briefly
unavailable, so a partial refresh is still a partial answer rather than a failure.

### Duplicate postings and closed roles

The same role can arrive twice, once from an employer's own board and again
through a search API that indexes it. Each posting is stored under its provider
and provider id, and it also carries a `canonical_url`: the URL with its fragment
and known tracking parameters (`utm_*`, `ref`, `gh_src`, and similar) removed,
its host lowercased, its remaining parameters sorted, and trailing slashes
dropped. Identity-bearing parameters are kept — Stripe's Greenhouse URLs put the
posting id in `gh_jid`, so dropping the whole query would merge hundreds of
roles. The feed offers one row per exact canonical URL, keeping the first row it
stored. This is deliberately not a company-and-title match, because two openings
with the same title at one employer are often different roles in different
cities. The second copy is kept in the table, not deleted, so its provider's next
refresh still updates it.

A posting can also be reported as closed from its detail panel. The report is
account-scoped: it hides that posting from the reporter's feed and scoring, and
undoing it restores both. One report does not close a posting for everyone — the
provider's own refresh remains the authority on whether a role is still listed.

### Saved searches and the email digest

`/jobs` can save the filters currently in the form under a name. A saved search
stores the values, not the results, and reuses the feed's own normalisers, so it
cannot hold a work mode or a salary currency the feed would reject. An account
can keep 20.

When `SAVED_SEARCH_DIGEST_ENABLED=true`, one daily run (UTC, default 07:30)
groups every enabled search by account and sends at most one plain-text email per
account, and only when at least one search has postings newer than that search's
`lastDigestAt`. The window starts at the search's creation for a new search, and
`lastDigestAt` moves only after the message is handed to the mail channel, so a
failed send retries the same window. Only verified addresses receive it.

Each email carries a per-search unsubscribe link to `/digest/unsubscribe`. The
link's random token is the capability: the page performs a POST when the person
clicks, so a mail scanner that prefetches links cannot turn the email off. It
turns off that search's email and keeps the search. The scheduler is off by
default because a local checkout can point at real SMTP.

### Importing and capturing roles

Pelagic does not scrape LinkedIn, Indeed, Glassdoor, or JobStreet. Those sites
prohibit automated collection, and a scraper would be blocked or create legal
risk. The product gets those roles through two customer-initiated paths:

- **List import** at `/jobs/import` reads a local CSV or JSON file. It detects
  common headers (title, company, location, URL, description, easy apply, posted
  date), falls back to that column order when there is no header, previews the
  mapped rows, deduplicates on URL or title + company, and sends at most 200 rows
  per request. The page chunks larger files.
- **Capture this job** and the in-page **job panel** in the browser extension
  read the posting you are viewing after an explicit click. The panel opens on
  LinkedIn, Indeed, Glassdoor, JobStreet, common ATS hosts and generic career
  pages; it prefers schema.org `JobPosting` JSON-LD, then falls back to visible
  board selectors, the heading and the meta description. It labels the source
  from the host (LinkedIn, Indeed, Glassdoor, JobStreet, or `CAPTURED`) and
  detects a visible **Easy Apply** control. Nothing is sent until **Save to
  tracker** or **Capture this job** is pressed.

`V18__tracked_job_imports.sql` adds `easy_apply` and `posted_at` to
`tracked_jobs`. The tracker shows both, can filter by source and easy apply, and
keeps the label distinct from automation: **easy apply is a discovery and
tracking fact, not permission to submit on a third-party board.** The customer
still applies on the original site. Imported and captured roles use the same
save path as a manually pasted role, so the 500-role cap and URL deduplication
apply.

### The application answers

`V9__application_profile.sql` holds the answers a form asks for and a resume
cannot supply: name parts, phone, location, links, work authorization,
sponsorship, salary expectation, notice period and how the customer heard about
the role. They are entered on the Account page and stored once per account.

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/application-profile` | The answers, plus `complete` and the missing labels |
| `PUT` | `/api/application-profile` | Replace them; a blank clears an answer |

Work authorization and sponsorship are three-state (`YES`, `NO`,
`PREFER_NOT_TO_SAY`), not booleans: "prefer not to say" is an answer, and
collapsing it to "no" would state something the customer did not. Demographic
questions are not stored at all. `complete` is the automation gate; a partial
profile is reported as incomplete and the runner does not start.

A bare address (`linkedin.com/in/...`) is stored with `https://`; that is a
formatting fix, not an invented fact. Everything else is trimmed and stored as
written.

### Applications

`V7__application_runs.sql` records an application before it is an act, and keeps
the two apart. `POST /api/applications/prepare` freezes a packet for a scored
role and the current resume — the resume text, its hash, the deterministic cover
letter, the destination — and computes the SHA-256 of those exact JSON bytes.
The customer confirms *that hash*, which is what makes an approval mean the thing
that was displayed rather than a run id that may since have changed.

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/applications` | Every attempt, newest first |
| `GET` | `/api/applications/costs` | Account-scoped AI composition spend: all time, this month, recent attempts |
| `POST` | `/api/applications/prepare` | Freeze a packet for a saved role (201), or return the open attempt (200) |
| `GET` | `/api/applications/{id}` | The run with its frozen packet |
| `GET` | `/api/applications/{id}/events` | How it got to its current state, oldest first |
| `POST` | `/api/applications/{id}/confirm` | Authorise the exact packet, by hash |
| `POST` | `/api/applications/{id}/submitted` | Report that the browser submitted it |
| `POST` | `/api/applications/{id}/failed` | Report why a confirmed submission did not go through |
| `POST` | `/api/applications/{id}/cancel` | Stop an attempt before it was sent |

The state machine is `PREPARED → CONFIRMED → SUBMITTED`, with `FAILED` and
`CANCELLED` terminal. Only `CONFIRMED` can be reported submitted, so a run
cannot skip the step where a person approved it. A submission stamps
`applied_at` and moves a `SAVED` role to `APPLIED`; a role already further along
is left there, because a late report must not drag an interview back.

One application per role per channel: a submitted attempt refuses another
prepare, and a retry after a failure or cancellation takes the next attempt
under a unique key. Two clicks cannot become two applications.

`V17__ai_composition_usage.sql` is the AI cost ledger, deliberately separate
from `application_usage`. It records one row per COMPOSED or FALLBACK attempt,
with the composer's token estimate and the dollar estimate at the configured
rate. A DETERMINISTIC packet spends nothing and is not stored. A provider failure
is stored with null tokens and cost and counted as unknown, not zero: the row
still shows that the attempt happened. Deleting a run clears the row's `run_id`
but keeps the cost; deleting the account removes its rows. The
`GET /api/applications/costs` endpoint returns all-time and current-month totals
plus the latest 20 attempts. The ledger never changes an application allowance.

The service does not submit anything. The executor is the browser extension in
`extension/`: it fills the real form in the customer's own signed-in session,
submits when every required answer is known and no challenge is present, and
reports the outcome back to the routes above. When it cannot be certain — a
CAPTCHA, a multi-step form, an unanswerable required question, a consent
checkbox — it stops, reports `blocked`, and brings the tab forward. No job-board
password is stored, and no CAPTCHA is solved.

### Automation and subscriptions

`V8__automation.sql` adds the layer that sends applications without the customer
starting each one. It is three tables and a clear division of labour:

- `subscriptions` — the entitlement. A plan names a monthly allowance
  (`FREE` 0, `STARTER` 200, `PRO` 600), and a separate `automation_enabled`
  flag is the standing instruction. A paid plan with automation off spends
  nothing: paying and authorising are not the same consent. Pro is 600 rather
  than 1,000 because the default daily ceiling is 22 sends: 22 × 28 = 616, so
  the headline number is deliverable even in February. It is not a number the
  daily limit would quietly refuse.
- `application_tasks` — a durable queue. The sweep prepares a packet, authorises
  it under the standing instruction, and queues the task. A browser claims the
  task under a ten-minute lease, submits the real form, and reports back.
- `application_usage` — the ledger, one row per application actually sent. Quota
  is counted from rows, never from a counter that can drift, and the rows have
  no foreign key to the role: deleting a tracked role does not refund quota.

**Review is the default, not an option.** `V19__review_gate_default.sql` moves
new and existing subscription rows behind the review gate. With
`AUTOMATION_ALLOW_UNATTENDED=false` (the default), a prepared packet stays in
`PENDING_APPROVAL` until a person releases it, and `PATCH
/api/subscription/automation` returns `409` if a client asks to turn the gate
off. This is the product's human-in-the-loop promise expressed as a server rule,
not a settings toggle. Mode B can lift it deliberately after the review record
and a tested stop control exist.

The sweep runs every minute (`app.automation.tick-ms`) and is bounded four ways:
the monthly allowance, `app.automation.daily-limit` (22), a per-tick cap (50),
and one attempt per role for ever. It only considers roles that are still
`SAVED`, scored at or above `app.automation.min-overall` (70), carrying both a
report and a link, and never attempted. Best fit goes first. A role the agent
cannot use becomes a `SKIPPED` task with the reason, so the next sweep explains
itself instead of asking again.

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/subscription` | Plan, allowance, used, in flight, remaining, daily ceiling, period |
| `PATCH` | `/api/subscription/automation` | Turn the standing instruction on or off |
| `GET` | `/api/automation/tasks` | Every task and why it ended as it did |
| `POST` | `/api/automation/tasks/claim` | Take the oldest queued task and its frozen packet (204 when empty) |
| `POST` | `/api/automation/tasks/{id}/submitted` | The real form was sent; consumes one application |
| `POST` | `/api/automation/tasks/{id}/failed` | The form could not be sent; costs nothing |
| `POST` | `/api/automation/tasks/{id}/blocked` | A CAPTCHA or an unanswerable question; costs nothing |

Only a reported submission consumes quota, in the same transaction as the run's
`SUBMITTED` state, so a failure never costs the customer an application and a
submission and its cost cannot disagree. Reporting the same task twice counts
once. An abandoned claim is requeued when its lease expires; after three claims
it is blocked, with the reason kept.

The control room at `/dashboard/audit` is a read-only history of every run:
packet hash, composition status, answer confirmations, timeline events and the
browser's outcome. It reads the existing `GET /api/applications`,
`GET /api/applications/{id}` and `GET /api/applications/{id}/events` endpoints,
plus `GET /api/applications/costs` for the AI cost ledger. Approval and skipping
stay on `/dashboard/automation`, so the audit view adds no mutation path and
cannot release a frozen packet.

The server still does not submit. At a hundred or a thousand applications a
month, server-side form automation against major boards is a fast route to
banned accounts, and evading CAPTCHAs is not something this product will do. The
browser is the executor because it is the only place with the customer's own
session and a person within reach when a form asks something the agent must not
guess. The extension in `extension/` is that browser; it can only submit a form
whose every required answer is already written down.

Plan assignment has two paths. When Stripe is configured, Checkout creates the
subscription and the signed webhook updates the row. When it is not, a plan is
changed by whoever operates the product. The supported command validates the
plan and updates one account in a transaction:

```powershell
.\tools\set-plan.ps1 -Email someone@example.com -Plan STARTER
.\tools\set-plan.ps1 -Email someone@example.com -Plan PRO -Automation true
.\tools\set-plan.ps1 -Email someone@example.com -Plan FREE -Status PAUSED
```

`-Automation` is separate from the plan on purpose: paying for an allowance and
authorising the browser to send without review are different consents. Omit it
to leave an existing row's setting alone; a new row starts with automation off.
`FREE` cannot enable automation because it has no allowance. The account must
already exist and be verified.

### Billing with Stripe (optional)

`V12__stripe_billing.sql` adds `stripe_customer_id` and
`stripe_subscription_id` to the existing subscription row. The plan and status
remain the product's entitlement; Stripe only supplies the identity of the
customer and subscription.

The flow is server-side:

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/api/billing/checkout` | Create a Stripe Checkout Session for `STARTER` or `PRO`, monthly or annual |
| `POST` | `/api/billing/portal` | Open the Stripe Billing Portal for the account's customer |
| `POST` | `/api/billing/cancel` | Schedule cancellation at the end of the paid period; returns the updated entitlement |
| `POST` | `/api/billing/webhook` | Verify the Stripe signature and apply subscription events |

The browser never sends a price or an amount. The server selects the price ID
from its own environment and puts the account id and plan in the session and
subscription metadata. The webhook accepts
`checkout.session.completed`, `customer.subscription.created`,
`customer.subscription.updated` and `customer.subscription.deleted`; it maps
Stripe's `active`/`trialing` to `ACTIVE` and everything else to `PAUSED`. The
webhook route is public at the HTTP layer because Stripe cannot carry a Pelagic
JWT, and it verifies the raw body against `STRIPE_WEBHOOK_SECRET` before changing
anything.

`V16__stripe_webhook_events.sql` adds the idempotency and ordering log. A
verified event is stored once by its Stripe id, so a retry is acknowledged
without applying the change again. The event's `created` timestamp and
subscription id are compared with the newest applied event for that
subscription, so a cancellation that arrives after a later renewal is recorded
as `STALE` and ignored. `StripeWebhookTest` signs payloads with the same HMAC
scheme Stripe uses and covers a valid checkout, a bad signature, a duplicate
delivery, an out-of-order cancellation, and a visible cancel-at-period-end
state.

`V20__billing_cancellation.sql` adds `cancel_at_period_end` and
`billing_period_end`. The customer can schedule a cancellation from Billing &
plan without emailing support or hunting through the portal. The plan and
remaining allowance stay usable until the paid period ends, Stripe stops the
next renewal, and the webhook keeps the visible state in step if the customer
later resumes or changes the subscription in Stripe. A charge after a scheduled
cancellation is treated as a bug, not a policy position.

Configure all six values, in test mode first:

```text
STRIPE_SECRET_KEY=sk_test_...
STRIPE_WEBHOOK_SECRET=whsec_...
STRIPE_STARTER_MONTHLY_PRICE_ID=price_...
STRIPE_STARTER_ANNUAL_PRICE_ID=price_...
STRIPE_PRO_MONTHLY_PRICE_ID=price_...
STRIPE_PRO_ANNUAL_PRICE_ID=price_...
```

The pricing page calls `/api/config` and only offers a checkout when every value
is present. A partial configuration is treated as "billing not connected", not
as a card form that fails after the customer has typed a card number. To test the
webhook locally:

```powershell
stripe listen --forward-to localhost:8080/api/billing/webhook
```

Use the `whsec_...` value printed by `stripe listen` as
`STRIPE_WEBHOOK_SECRET`. In production, register the deployed
`https://<api-host>/api/billing/webhook` endpoint in the Stripe dashboard. The
server stores no card data; Stripe hosts the payment and portal pages.

And the engine can only apply to roles that are in the tracker, so the allowance
is a ceiling rather than a promise. Sourcing now supplies those roles, and the
sweep keeps the queue bounded by the allowance, the daily limit and one attempt
per role.

### The browser extension

`extension/` is the executor, the in-page job panel, and the capture surface. It
is Manifest V3, uses no remote code and no third-party libraries, and has six
moving parts: a service worker that ticks once a minute and answers explicit
capture and panel requests, content scripts for the named job boards and common
ATS hosts, a shadow-DOM panel, a filler injected into the employer page, a popup,
and a small storage area. `capture.js` reads one active posting only after a
click; the panel never crawls, follows a link, or opens job boards in the
background.

On a job board, clicking a job card opens the panel with the title, company,
location, source and easy-apply label. On a single posting the extension shows a
small **Pelagic** launcher first. The panel's **Save to tracker** action uses the
same `POST /api/tracker/import` path as the toolbar capture, so the 500-role cap,
URL deduplication, and existing `APPLIED`/`INTERVIEWING` statuses still apply.
**Show job panel on this page** in the popup, and the right-click **Show Pelagic
job panel** action, cover sites outside the built-in list without granting the
panel automatic access to every origin.

To load it while it is not in a store:

1. Open `chrome://extensions`, turn on Developer mode, choose **Load unpacked**,
   and pick `extension/`.
2. Sign in at `http://localhost:5173`, open **Account → Application answers** and
   fill every field the runner needs.
3. Grant a plan and turn automation on
   (`.\tools\set-plan.ps1 -Email you@gmail.com -Plan STARTER -Automation true`),
   then open the extension and press **Connect**. It reads the site's existing
   `token` from the sign-in tab; there is no second password.
4. Press **Run one now** to claim immediately, or leave the one-minute alarm to
   do it.

The popup's **Connection** panel changes the API and site addresses. The
manifest declares `http://localhost:8080/*` and `http://localhost:5173/*` for the
local build, plus `http://*/*` and `https://*/*` because the employer's form can
be on any origin. The declared content scripts are narrower: they run only on
the named job boards and common ATS hosts. Every other origin is untouched until
the person presses **Show job panel** or uses the context menu. A store build
should narrow the broad host permissions to an allowlist or optional per-origin
grants.

A run is: claim one task under its lease, open the job link in an inactive tab,
generate the PDF from the frozen packet's resume text, inject `filler.js`, fill
only the fields whose labels it recognises, verify the required fields are
non-empty, click the submit control, and look for a confirmation. A confirmed
submission reports `submitted` and closes the tab; a confirmation has to be new
after the click, so a "thank you" line already in the posting is not counted.
Everything else reports `blocked` or `failed` and costs no quota. A blocked tab
is left open and brought forward, and the runner pauses until **Done** is
pressed; the server cannot queue another application behind a form that is
waiting for a person.

It fills single-page forms. A form behind a second "Continue" step, a CAPTCHA, a
required demographic question, a required consent checkbox, or a required field
it cannot classify is a stop, not a guess. The application profile has no EEO
data, by design. It also picks one form — a résumé upload, or two identity fields
and an application-shaped submit — and stays inside it, so a header search box or
a footer newsletter signup on the same page is left alone.

Tests that do not need Chrome:

```
npm run test:extension
npx playwright test e2e/extension-panel.spec.ts
node tools/mock-ats-server.cjs
```

`npm run test:extension` covers the pure URL, card-click and draft rules for the
panel, in addition to the filler and capture parsing. The Playwright panel spec
serves a LinkedIn-shaped posting, injects the real content scripts, clicks a job
card, saves the role, and checks the draft sent to the tracker. It also covers
the board-selector fallback when a page has no JSON-LD.

`tools/mock-ats-server.cjs` serves a fillable form and a harness that runs the
real `extension/filler.js` in the page with a sample profile; `?captcha=1`,
`?unknown=1`, `?consent=1` and `?multistep=1` exercise the stops, `/search` must
be refused as "not an application form", and a footer signup on the form page
must be left untouched. The clean form fills and submits; the variants block
with a reason.

### The plan

`GET /api/pipeline/plan` says what to do about each saved role, and when: score
one that was never scored, decide on one scored three days ago, follow up on an
application nobody answered, prepare for an interview, answer an offer. It is a
plain function of the rows and the clock — `PipelinePlanner`, with no model and no
database in it — because "when should I chase this?" has an answer that can be
written down and tested, and a model asked the same question would give a
slightly different one every time.

The follow-up cap is arithmetic rather than a stored count. The dates are derived
from the day the application went out, so there can be no third follow-up and no
two asked for on the same day. After the second goes unanswered the role drops
out of the plan: the row stays in the tracker, and only the asking stops.

The endpoint is read-only, and its whole subtree is in `SECURED_ENDPOINTS` beside
the tracker's. Working out what is owed and doing it are separate acts, so
nothing here can move a role, send anything, or change what you see elsewhere.

### Writing from a report

Two more endpoints derive something from a finished evaluation. Both are behind
sign-in, because both read the person's own report:

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/api/cover-letter` | A cover letter drafted from the report |
| `POST` | `/api/interview-prep` | The posting's requirement lines as the questions to be ready for |

Neither is written by a model, and that is the design rather than an omission.
The report already holds the only two things either feature needs — the posting's
requirement lines, and the resume line (or the silence) that answers each one —
so both can be assembled deterministically from it:

- **The cover letter quotes the resume rather than paraphrasing it.** Under each
  of the posting's requirements it puts the resume line that answers it, word for
  word. Paraphrasing is where overstating starts, and a letter that overstates is
  worse than no letter. Three claims at most, because three make a letter and six
  make an appendix.
- **The requirements nothing supports are reported, not written in.** They come
  back in `omitted` so the page can show them beside the letter, and they stay
  out of the letter itself — a letter is the applicant's argument, not an audit.
- **The interview questions do not splice the posting into a sentence.** A
  requirement is displayed as the subject of the question, above it. Dropping a
  posting's own wording into the middle of a prompt produces "the work you have
  done on mentor four engineers", which is how the first version read.
- **Readiness is the report's own judgement, re-read.** A requirement with a
  supporting line is *covered*; one without is *open*. The open ones are the
  useful half.

Because no key is needed, both work on every account rather than only on the ones
that have configured a provider — which is why they are not behind the same
`aiConfigured` flag as the AI editor. Adding a model-written variant later would
be a second endpoint, not a rewrite of these.

---

## Project layout

```
src/                      React app
  lib/api.ts              All backend calls (single place for base URL + errors)
  pages/                  Route components
  components/             Layout, ScoreRing, Preparation (letter + questions)
java-backend/
  src/main/java/com/jobagentic/
    controller/           REST endpoints (evaluation, auth, tracker, sourcing, runtime config)
    service/              Evaluation, resume editing, tracker, sourcing, writing, auth, JWT, PDF/DOCX
    service/sourcing/     Greenhouse, Lever, Ashby, public-feed and keyed-search clients; board parsing and normalization
    repository/           Spring Data JPA repositories
    model/                JPA entities and the report shape
    config/               Security, JWT filter, OAuth2 success handler
  src/main/resources/
    db/migration/         Flyway migrations (the source of truth for the schema)
docs/                     Product documentation, written for users
ml/                       Offline synthetic-data + cross-encoder harness (not in the API)
public/                   Static assets (favicon, images)
docker-compose.yml        Optional local PostgreSQL
tools/                    Local helpers: mock OpenAI-compatible server, mock SMTP
                          server, start/stop scripts (including the private
                          PostgreSQL cluster), the H2-to-PostgreSQL copy, the
                          operator plan assignment, and the checks above
```

## Notes and limits

- Verification codes are stored as a keyed hash, never in the clear, with a
  10-minute expiry, and the endpoints that check a credential are rate limited
  per client IP. Scoring (`/api/evaluate`, `/api/evaluate/file`) and suggestion
  feedback have their own hourly bucket, separate from provider calls, so one
  session cannot turn the CPU-heavy path or the research store into a flood.
  Those counters live in memory, so they protect a single instance rather than a
  cluster; a fleet needs a shared store such as Redis.
- A password reset is the one way into an account without the old password, so it
  is deliberately narrow. The reply never reveals whether an address is
  registered here, the code is single-use and expires in ten minutes, and
  completing the reset retires every token issued before it — including on the
  device that completed it, which is handed a fresh one instead. Reading the code
  out of the mailbox also confirms the address, because that is the same proof
  the signup code asks for.
- Sign-up is limited to the domains in `SIGNUP_ALLOWED_DOMAINS` (Gmail by
  default) and, when `SIGNUP_VERIFY_MX` is on, to domains whose DNS can receive
  mail. Neither proves that a mailbox exists — only the emailed code does — and
  the DNS check is skipped when the resolver cannot be reached, so it is a speed
  bump for fraud rather than a guarantee.
- Sessions are stateless JWTs kept in `localStorage`. A Content-Security-Policy is
  in place (`script-src 'self'`, `object-src 'none'`, `frame-ancestors 'none'`), so
  injected markup cannot become script, and `X-Frame-Options: DENY` blocks framing;
  `Referrer-Policy: no-referrer` keeps the URL out of outbound requests. What the
  CSP does not change is that a script running on the page can still read the token
  out of `localStorage`. Moving it to an httpOnly cookie is the stronger fix, and
  it would cost the header-only authentication that currently lets a password
  change end sessions it never issued.
- Passwords are between 8 and 72 characters. The ceiling is BCrypt's: it works on
  the whole input and ignores everything past its 72nd byte, so a longer password
  would not be the password the person thinks it is. Request bodies are capped at
  2 MB (uploads at 10 MB) and rejected with a 413 before they are read, and every
  field a caller supplies has an upper bound.
- The API authenticates from the `Authorization` header and nothing else.
  `/api/**` runs on its own `STATELESS` filter chain, so no cookie or session can
  stand in for a token — which is what lets a password change end sessions it
  never issued. The other chain exists only for the OAuth2 handshake, which needs
  a session to carry its authorization request across the redirect.
- The demo scorer is lexical and deterministic by design — the honest improving
  metric is exact-term coverage, not a fabricated percentage.
- Saved roles are the account's own data, and a stored report contains the quotes
  the evaluation lifted from the resume. Removing a role, or the account, removes
  them — so "delete my account" covers the tracker too.
- The tracker itself does not follow postings or notify anyone. A role is a row
  that you, an evaluation, or sourcing put there. Sourcing is the one component
  that fetches public ATS boards, on a schedule or an explicit refresh; it never
  signs in to an employer, stores a job-board password, solves a CAPTCHA, or
  applies. The plan still only reads.
- The resume is stored only when it is kept on the account, as a version log;
  the workspace still reads the browser's copy. Sourcing and automation require
  the account copy. A prepared application freezes the text it will send, so
  pruning a version cannot rewrite what was sent.
- Sourcing is only as good as the third-party boards. They can be slow,
  rate-limited, truncated at the per-board cap, or briefly unavailable, and a
  partial refresh is not rolled back into a failure. The cache is shared across
  accounts, any signed-in account may trigger a manual refresh (bounded by the
  lock and cooldown), and the scheduler is single-instance. None of that changes
  the rule that postings are read, never applied to.
- An application is recorded, not sent. The run freezes a packet, the customer
  confirms that packet's hash, and the customer's browser reports the outcome.
  Nothing here stores a job-board password, solves a CAPTCHA, or submits on its
  own. That is also the limit: the server cannot see the browser's click, so a
  reported submission is the customer's attestation, not proof.
- One application per role per channel. A submitted attempt refuses another
  prepare; a failed or cancelled one takes the next attempt number, under a
  unique key. Preparing is also serialised on this instance, like the rate
  limiter, so two clicks cannot both pass the open-attempt check.
- The cover letter is a draft, not a finished letter. It is honest by
  construction and flat by construction: it states each requirement beside the
  resume line that answers it, and rewriting that into something a person would
  want to read is the applicant's job. It is deliberately not a model's job
  either, because a model asked to "write a cover letter from this resume" will
  happily write one the resume does not support.
- The interview questions are prompts derived from the posting's own lines, not a
  prediction of what will be asked. What they add is the covered/open split: the
  questions with no supporting line in the resume are the ones to prepare, and
  that judgement is already computed by the evaluation.
- The cover letter's sign-off name is read from the resume's first line, or from
  the resume's file name. When neither looks like a name it prints `[your name]`
  rather than guessing — a visible fill-in beats a plausible-looking wrong name.
