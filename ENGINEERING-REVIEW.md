# Engineering review

An owner-facing record of the security, database, operations and testing checklist
that was reviewed against this codebase. It is written for whoever runs and changes
Pelagic — not for people using it, whose documentation lives in `docs/`.

Each entry says what was checked, what the answer is, and what backs the answer up.
Where something was wrong it says so plainly, including the ones that were fixed and
the ones that were deliberately left alone. "Not built" is a decision, not an
oversight, and the reason matters more than the status.

Everything here was checked against the running application rather than read off the
source: the headers, the status codes and the timings below came from
`http://localhost:8080`, with the backend built from this tree.

---

## How to check any of it again

| What | Command |
| --- | --- |
| Backend tests (342) | `cd java-backend && .\mvnw.cmd test` |
| Frontend build and typecheck | `npm run build` |
| Public browser smoke tests | `npm run test:e2e` |
| Known CVEs, both halves | `npm run check:dependencies` |
| Credentials in the working tree | `npm run check:secrets` |
| The two scorers still agree | `cd java-backend && .\mvnw.cmd test -Dtest=ScoringParityTest` |
| Regenerate the scoring contract | `npm run check:scoring-parity` |
| Start it | `.\tools\start-backend.ps1 -Rebuild` |

---

## Authentication and sessions

| Concern | Status | What it is |
| --- | --- | --- |
| Password storage | Done | BCrypt, strength 12. `PasswordService` is the only thing that encodes or re-encodes, so there is one place to audit. |
| Password length, floor **and ceiling** | Fixed | Was a floor of 8 and no ceiling. A password is fed to BCrypt, whose work grows with its input and which ignores everything past the 72nd byte — so an unbounded one buys the account nothing and lets anyone make the server work harder. Now `InputLimits`, applied across register, sign-in, change and reset. The forms match, so the browser refuses it first. |
| Sign-in timing | Fixed | An unknown address used to short-circuit before the hash comparison and answer measurably faster, which is a way to ask whether an address is registered here. `PasswordService.matchesNothing` now runs a real BCrypt comparison against a hash generated at startup, so both paths do the same work. |
| Account enumeration | Fixed | `/login`, `/verify`, `/send-verification`, `/forgot-password` and `/reset-password` all answer identically whatever the truth is. Verified live: an address that exists and one that does not return byte-identical bodies and the same status. |
| Verification and reset codes | Done | Six digits, stored only as an HMAC-SHA256 hash keyed on a value derived from the JWT secret under its own domain separation, single-use, ten-minute expiry, compared with `MessageDigest.isEqual`. A leaked database therefore contains no working codes. |
| Codes never reach the log | Fixed | When the mail server refused, the sender used to "fall back" to printing the code in the application log — so a mail outage, a rotated app password or a rate limit turned every in-flight signup and password reset into a working account-takeover for anyone who could read a log. The fallback is gone; a failed send is reported and the person asks for another. The console channel still exists for the no-mail-server case, which `ProductionGuard` refuses under `prod`. |
| Session invalidation | Done | JWTs carry a `ver` claim compared against `User.tokenVersion`. Changing a password bumps it and returns a replacement token, so every other session dies; completing a password reset does the same. A token minted before the change is refused. |
| Token lifetime | Done | 24 hours (`jwt.expiration`), with the version check as the revocation mechanism. |
| Brute force | Done | `RateLimitFilter`: 20 attempts per 300 s per client IP per endpoint, sliding window, 429 with a JSON body. Per endpoint so that a flood against one route cannot lock anyone out of another. Provider-backed AI routes have a separate 30-per-hour budget, so a normal edit session is not affected by an authentication flood and a script cannot turn one account into an unbounded provider bill. |
| OAuth token handoff | Done | The post-login redirect carries the token in the URL **fragment**, which never reaches the server or a `Referer` header, and the callback reads it and clears the address bar with `replaceState`. |
| Signup domain policy | Done | Gmail only by default (`app.signup.allowed-domains`), MX-checked via JNDI. One account per mailbox: `EmailAddress.canonical()` plus a unique `email_canonical` column. A DNS failure allows the address rather than blocking it — a resolver blip should not stop a signup. |
| MFA | **Not built** | A password plus a mailbox is the whole of it. TOTP needs enrolment, recovery codes and a UI, and for a single-account product the cost is real while the benefit over a strong password on a verified mailbox is smaller than it looks. Worth revisiting if this ever serves more than a handful of people. |
| Refresh tokens | **Not built** | Sessions are a 24-hour JWT. A refresh token would add a second credential to store, rotate and revoke, and the version claim already covers the case refresh tokens usually exist for — killing someone else's session. |

## Input handling

| Concern | Status | What it is |
| --- | --- | --- |
| Bounds on every request body | Done | `@Size`, `@NotNull` and `@Valid` across the evaluation, editor, cover-letter, interview-prep and tracker DTOs, plus the auth DTOs brought in line during this review. |
| Bounds on the whole request | Done | `RequestSizeLimitFilter` rejects anything over `app.max-request-bytes` (2 MB) with a 413 before it is read. Uploads are exempt and capped separately at 10 MB, with `max-swallow-size` above that so a client sending more still gets an answer rather than a dropped connection. |
| A pathological resume cannot stall the scorer | Fixed | The email pattern had no leading boundary, so the engine retried it at every position in a long run of text with no `@` in it — quadratic. A 100 KB resume took about 85 seconds to reject. Both scorers now use the same leading-boundary form. Measured after the fix: 100 KB in **0.11 s**. |
| Missing optional job fields | Fixed | A posting with no seniority, domain or salary is normal and is what a pasted advert often looks like. `jobSeniority` threw on a null label and turned the whole evaluation into a 500; it now returns the neutral rank, and the address helpers are null-safe on both sides. |
| Upload content, not just its name | Done | `FileExtractionService` checks the extension **and** the magic bytes (`%PDF`, `PK\x03\x04`, the legacy OLE header), caps the file at 10 MB and the extracted text at 200,000 characters. An extension is a claim; the bytes are the evidence. |
| Skill terms are whole words | Fixed | Both scorers used a plain substring test, so "storage" counted as RAG, "research" as search, "algorithm" as Go and "philosophy" as HIPAA. `containsTerm` now requires non-alphanumeric boundaries, and the parity contract has a case built from those collisions. This changes scores for the better: a false hit was hiding a real gap. |
| The multipart evaluation path validates its posting | Fixed | `/api/evaluate/file` built a new `ObjectMapper` and never checked the parsed `JobPosting`, so malformed JSON and a posting with no description became a 500. It now uses the shared mapper, validates the DTO, and returns a 400 that names the field. |
| AI input bounds | Done | `/api/edit-resume`, `/api/improve-suggestions` and the document endpoints use bounded DTOs; missing fields are a 400. The AI editor also caps the combined prompt at 40,000 characters and rejects an oversized request before the provider is called. An unconfigured provider is a 503, not a 500. The edit path asks for temperature 0; suggestions may vary. |
| Document generation | Done | PDF and DOCX requests are bounded instead of taking an unbounded map. PDFBox's standard Helvetica cannot encode emoji or CJK, which used to surface as a generic 500; it now returns a 400 that points at the DOCX alternative. |
| Client errors are not server errors | Fixed | A request that was wrong before any handler ran — a missing query parameter, a body with the wrong content type, the wrong verb — fell through to the catch-all and came back as **500 "Something went wrong"**, and wrote a stack trace for every malformed probe. That is a lie about whose fault it was, and it buries the real errors. Now 400, 405 and 415, with one message that does not name the parameter or the type it wanted. |
| Nothing internal in an error body | Done | The catch-all logs the exception server-side and returns a fixed sentence. Verified: no class names, no packages, no paths, no SQL. |
| Cross-site scripting | Done | React escapes by default and there is no `dangerouslySetInnerHTML` anywhere in `src/`. The CSP is the second layer: `script-src 'self'`, no `unsafe-inline` for scripts, `object-src 'none'`. Scored HTML cannot become script. |
| Clickjacking | Done | `frame-ancestors 'none'` in the CSP and `X-Frame-Options: DENY`, on both filter chains, including error responses. Verified live on a 200 and a 404. |
| Open redirect / SSRF | Done | There is no endpoint that fetches a URL the caller supplies. Job adverts are pasted as text; the product never dereferences them. |
| CRLF in headers | Done | Download filenames are rebuilt from a safe character set rather than passed through, so a name cannot inject a header. |

## Transport and the browser

| Concern | Status | What it is |
| --- | --- | --- |
| Security headers | Done | Verified live: `Content-Security-Policy`, `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`, `Referrer-Policy: no-referrer`, `Permissions-Policy` denying camera/microphone/geolocation/payment/USB, and `Cross-Origin-Opener-Policy: same-origin`. `Strict-Transport-Security` is sent on HTTPS only — over a plain-HTTP development connection it is correctly absent, and a browser would ignore it anyway. |
| CORS | Done | A named allow-list, not a wildcard, with named allowed headers, `Content-Disposition` exposed for downloads, and a one-hour preflight cache. A controller-level `@CrossOrigin(origins = "*")` used to sit on the evaluation controller and contradict the configuration; it is gone. Verified live and in a test: an unlisted origin is refused with 403 and no `Access-Control-Allow-Origin`. |
| Caching | Done | API responses are `no-store`, so a shared machine cannot replay one from the disk cache. |
| Route metadata | Done | `RouteMeta` sets the title, description, canonical URL, Open Graph and Twitter tags on every route. Public routes are indexable; account, workspace, auth and report routes are `noindex, nofollow`. `public/robots.txt` disallows those paths as a second signal. |
| API is stateless | Done | Two filter chains: `/api/**` is `STATELESS` and reads a bearer token, and only the page and OAuth2 routes keep a session. Because no API response is authenticated by a cookie, CSRF does not apply to it — which is a consequence of the design rather than a setting, and worth saying out loud because it is the usual reason that class of bug is missed. |
| Request smuggling / transfer encoding | Covered by the platform | Tomcat 10.1 (patched, see below) rejects the ambiguous forms. There is no proxy in front of the app in the shipped image. |

## Data

| Concern | Status | What it is |
| --- | --- | --- |
| SQL injection | Not present by construction | Every query goes through Spring Data JPA or a derived query method. There is no `@Query` with string concatenation, no `createNativeQuery`, no `EntityManager.createQuery` built from input. |
| Schema is versioned | Done | Flyway, `V1`–`V14`, applied on startup and verified against both H2 and PostgreSQL 18.3. Flyway is pinned to `11.20.3`, the last 11.x release, so PostgreSQL 18 no longer produces the "newer than tested" warning while Spring Boot 3.5's Flyway autoconfiguration keeps its expected API. |
| Database portability | Done | The migrations are portable ANSI SQL. `flyway-database-postgresql` is an explicit dependency, because Flyway 10 no longer ships database support in `flyway-core`; without it PostgreSQL fails at startup with "Unsupported Database". `tools/copy-h2-to-postgres.ps1` moves the old H2 data across, preserving ids and advancing every identity sequence. |
| Uniqueness | Done | Unique `email_canonical` (one account per mailbox, case- and dot-insensitive), the tracker upserts on `job_url` falling back to title plus company, sourced postings are unique on `(provider, external_id)`, and a match is unique on `(user_id, sourced_job_id)`. |
| Referential integrity | Done | Tracked jobs reference the owner with `ON DELETE CASCADE`, so deleting an account cannot leave rows behind. Sourced matches cascade with both the account and the posting. |
| Query performance | Done | Index on `(user_id, updated_at)` for the tracker's own listing, and indexes on the sourcing feed's `(active, posted_at)` and match lookups. Evaluated by reading the access patterns; no N+1 — the report is one row, the tracker list is one query, and the feed page is one query plus this account's decisions. |
| Concurrency | Done | Write paths are `@Transactional`. Saving a tracked job is an idempotent upsert, so two saves of the same posting converge instead of racing. A refresh holds one process-local lock and a cooldown, and each board is applied in its own transaction so a bad board cannot roll back the others. |
| Optimistic locking | **Not built** | Every row here has one writer — one person editing their own tracker. A `@Version` column would add conflict handling for a situation that does not arise. It becomes worth adding the moment two people can edit one record. |
| Consented corpus is three separate streams | Done | With `TRAINING_CORPUS_ENABLED=true` and a valid 32-byte AES key, a submission is stored only when the person ticks consent. Raw resumes are AES-GCM encrypted under `resumes-YYYY-MM/`; de-identified `keyword-observations-YYYY-MM/` rows feed the effectiveness analysis; `suggestion-feedback-YYYY-MM/` rows record what someone did with an AI suggestion. The feedback stream is never read by `KeywordEffectivenessService`, so an accepted suggestion cannot be counted as measured score lift. All three files carry the same one-way subject hash, so an email change renames them and account deletion removes them; retention is enforced on write and on read. |
| Payments | Wired, visibly off | Stripe Checkout, the customer portal and the signature-verified webhook are implemented, but `GET /api/config` reports billing as disconnected until `STRIPE_SECRET_KEY`, `STRIPE_WEBHOOK_SECRET` and all four price IDs are set, and the pricing page shows that state rather than a button that would fail. No card data reaches this server: Checkout is hosted by Stripe, and only the subscription state and customer id are stored. Entitlements can still be granted deliberately with `tools/set-plan.ps1`. |

## Files and exports

| Concern | Status | What it is |
| --- | --- | --- |
| Path traversal in downloads | Done | `DownloadNames.safe()` strips directories and unsafe characters and emits an RFC 5987 `filename*` alongside the plain one, so a name with an accent survives and a name with `../` does not. Verified live with a name of `../../evil"name.txt`. |
| Path traversal in the SPA fallback | Done | `SpaFallbackFilter.clean()` resolves `.` and `..` and refuses anything that escapes the root, plus backslashes and NUL. A request for `/../../etc/passwd` never reaches a filesystem read. |
| Denial of service through a document | Done | Size caps, extraction caps and magic-byte checks as above; extraction runs on a bounded input. |
| Zip bombs in DOCX | Covered | Apache POI reads into memory; the 10 MB cap is what bounds it, rather than trusting a nested expansion ratio. |

## Logging and privacy

| Concern | Status | What it is |
| --- | --- | --- |
| Account events are recorded | Done | `AuditLog` (logger `com.jobagentic.audit`) writes sign-in and its failures with a reason, sign-up, email verification, password change and reset, and account deletion — each with the user id and the client address. Enough to answer "what happened to this account", which is the only question it needs to answer. |
| Secrets in logs | Done | Passwords, tokens and codes are never logged. The one console path that prints a code says **DEVELOPMENT ONLY** and cannot be reached under `prod`. |
| Structured logging, shipping, retention | **Not built** | Text logs to stdout, which is what a container host collects. JSON and a shipping pipeline add a dependency and an operational surface for a deployment that has one instance and one reader. |
| Metrics and actuator | **Not built** | `/api/health` and `/api/config` exist and are what the container healthcheck uses. Exposing the actuator would add endpoints that reveal internals to anyone who finds them, which is a poor trade at this size. |
| Trusting `X-Forwarded-For` | Handled deliberately | `RateLimitFilter` reads `getRemoteAddr()` rather than the header, so a caller cannot rotate a made-up address to dodge the limit. Behind a proxy the framework resolves the real address; exposed directly, everyone shares one bucket. That is the safe direction, and it is written down here because it is a trade, not a bug. |

## Dependencies and supply chain

| Concern | Status | What it is |
| --- | --- | --- |
| Library CVEs | Done | `tools/check-dependencies.mjs` resolves the whole Maven tree and asks OSV about every jar, then runs `npm audit` for the frontend. Current result: `npm audit` clean, and one backend entry explained below. |
| Framework versions | Updated | Spring Boot 3.2.0 → **3.5.16**, PDFBox 2.0.29 → **2.0.37**, POI 5.2.5 → **5.4.1**. |
| Frontend toolchain | Updated | Vite 7.3.6 → **7.3.7**, clearing five launch-editor and dev-middleware advisories. `npm audit` now reports zero. |
| Patch bumps past the BOM | Done | Boot's BOM pinned a few artifacts behind their advisory fixes; each is lifted to a patch release inside the line Boot already chose, so no API moves. Tomcat 10.1.55 → 10.1.61, Jackson 2.21.4 → 2.21.8, PostgreSQL 42.7.11 → 42.7.14, Commons Lang 3.17.0 → 3.21.0, Log4j 2.24.3 → 2.25.5. The reasons are in `java-backend/pom.xml`. |
| Accepted advisories | **Allow-listed** | `spring-webmvc 6.2.19` is flagged twice: SSE stream corruption while rendering fragments, and a path limitation in `XsltView`. Neither is reachable - this application serves JSON and a static single-page site, registers no SSE endpoint and no view resolver, and never renders a template server-side. There is no fix on the 6.2 line; the remedy is Spring Framework 7 under Spring Boot 4, a large migration for two unreachable paths. `tools/check-dependencies.mjs` allows these two IDs on this exact version only, with the review date and reason in the source; a new advisory on the same jar, or the same advisory on another version, still fails the gate. `npm run check:dependencies` now exits 0. |
| Secrets in the repository | Done | `tools/check-secrets.mjs` scans the working tree for provider key shapes, private keys, JWTs, and literal datasource or mail passwords. It is clean. Files like `java-backend/.env` are treated specially: their contents are not reported, because a file whose whole purpose is to hold a secret will always "match" and a check that always fires is a check nobody reads. What is reported instead is the thing that can actually go wrong — that such a file has stopped being ignored. The tool verifies each one against the real `.gitignore` and `.dockerignore` rules and fails if either stops covering it. `.gitignore` now ignores `.env.*` rather than three named files, because a real `.env.production` is exactly the one a deployment creates. `.dockerignore` keeps `.env` out of the image. |
| A private signing key, not the published one | Done | `java-backend/.env` carries a generated 32-byte `JWT_SECRET`, so local development no longer runs on the placeholder that is committed to the repository. Confirmed by rotating it live: a token signed before the rotation is refused with 401, a token minted with the new key is accepted, and a token forged with the public placeholder is refused. A deployment needs its own, separate value. |
| Safety net against shipping a placeholder | Done | `ProductionGuard` refuses to start under `prod` if the JWT secret is still the committed placeholder, if it is shorter than 32 bytes, if no mail server is configured, or if the datasource is the embedded H2 file. `APP_ALLOW_UNSAFE_PRODUCTION=true` overrides it and says so loudly. |
| Container image scanning | **Not built** | `check-dependencies` covers libraries, not the operating-system packages in `eclipse-temurin:17-jre-alpine`. Those are covered by rebuilding the image, which picks up the current base. |

## Deployment and operations

| Concern | Status | What it is |
| --- | --- | --- |
| One artifact | Done | `Dockerfile` builds the site and the API into a single image served from one origin, so there is no CORS to configure between a front end and a back end and no pair of builds to keep in step. |
| Runs as a non-root user | Done | A `pelagic` user, `USER pelagic` before the entrypoint. |
| Healthcheck | Done | `wget` against `/api/health` with a start period, so the orchestrator waits rather than restarting a booting process. |
| Graceful shutdown | Done | `server.shutdown=graceful`, so an in-flight evaluation finishes instead of being cut off on redeploy. |
| Memory | Done | `-XX:MaxRAMPercentage=75`, so the JVM respects the container's limit rather than the host's total memory. |
| Compression | Done | Gzip for the responses worth compressing. |
| Passing the client address through a proxy | Done | `server.forward-headers-strategy=framework`. |
| Local start and stop | Done | `tools/start-backend.ps1` and `tools/stop-backend.ps1` load `java-backend/.env`, stop a previous instance, and wait for health before returning. `-Postgres` starts or stops the private PostgreSQL cluster as well; without it the H2 fallback is still single-writer. A jar cannot be replaced while it is running, so a rebuild stops first. |
| Plan assignment | Operator command | Billing is not connected, so `tools/set-plan.ps1` is the supported way to grant a plan: it validates the enum values, updates one account in a transaction, refuses an unknown email, and keeps the automation flag separate from the plan. |
| Sourcing refresh | Single-instance by design | A scheduler reads the configured public boards every six hours, and a signed-in account can trigger one manual read under a five-minute cooldown. Manual and scheduled reads share one process-local lock, so two replicas would each refresh on their own schedule until the lock is made shared. A board failure is reported, not fatal; a truncated board never deactivates the rows it did not return. |
| Infrastructure as code | **Not built** | The deployment target is one container and a database. Writing Terraform for that would be more moving parts than the thing it describes. |
| Backups | **Operator's** | The database is the only thing worth saving. Take the provider's snapshots and confirm a restore; nothing in this repository can do that for you. |

## Distributed systems, caching and messaging

Reviewed and **not fully applicable**: one process, one datastore, and two
in-process schedulers (automation and sourcing). There is no broker, no second
service and no replica. Recorded with reasons rather than left blank, because a
checklist that quietly skips a section is worse than one that says why the
section does not apply:

| Item | Why not |
| --- | --- |
| Sharding, replicas, read/write splitting, replica lag | One PostgreSQL database, one writer, no replicas. |
| Distributed transactions, sagas, two-phase commit, idempotency keys | Nothing spans two services. The one multi-step flow, saving a tracked job, is a single transactional upsert. |
| Consensus, leader election, split brain | One instance. |
| Message queues, event buses, outbox, dead-letter queues | No broker. The automation queue is a database table claimed under a lease, and the sourcing refresh is an in-process scheduled call. Every request is answered by the process that received it; report generation, cover letters and interview prep are computed inline and are deterministic. |
| Distributed tracing, correlation IDs across services | Nothing to correlate across. A single log stream is the trace. |
| Cache invalidation, cache stampede, warm-up | The sourced feed is a shared database cache, refreshed board by board on a schedule or explicit request; it is not a per-request cache, and a stale posting is deactivated on the next complete board read. A manual refresh is locked and cooled down so a page that has not changed cannot stampede six providers. |
| Circuit breakers, bulkheads, backpressure, retries | The outbound calls now include three public ATS APIs. Each has a bounded HTTP timeout and a per-board transaction, and a failed board is reported without rolling back the others. There is no retry loop, circuit breaker or bulkhead beyond that; a provider outage is allowed to be a partial refresh. |
| Horizontal scale-out and sticky sessions | The rate limiter's state is in memory, so several instances would each count separately. The sourcing scheduler and its lock are also process-local, so replicas would each refresh independently. Noted in the code and in `docs/troubleshooting.md` rather than hidden. Scale-out would need both moved to shared storage. |

Refresh tokens, optimistic locking, cursor pagination and down migrations are in
their topical sections above; each is a deliberate no, with the condition that would
change the answer.

## Testing

| Concern | Status | What it is |
| --- | --- | --- |
| Backend suite | 342 tests, green | `.\mvnw.cmd test`. Controller, service and provider-client layers, including the hardening regressions below. |
| Applied-at backfill | Done | `AppliedAtBackfillTest` inserts an APPLIED row with an event, one older than the event log, and one still SAVED, then runs the real `V11` file. The event date wins, `updated_at` is the fallback, SAVED stays null, and a second run changes nothing. |
| The two scorers agree | Done | `ScoringParityTest` replays `tools/scoring-cases.json` through the Java scorer and requires an exact field-by-field match against `tools/scoring-golden.json`, which the TypeScript scorer generates. Only the report id, its timestamp and the line naming which engine ran are excluded, because those cannot agree by construction. |
| …and it earned its place | Found 5 real bugs | Writing it exposed divergences that had been in the product the whole time: straight quotes on the Java side where TypeScript used typographic ones in the action and ATS text; `sentenceWindow` splitting on the punctuation itself rather than the whitespace after it, so the evidence quoted back to the user began mid-email-address; `evidence` written as `null` where TypeScript omitted the key; `jobSeniority` resolving key order differently because Java iterated a `HashMap`; and, worst, a posting labelled "Mid-Senior" scoring as one rank or another depending on hash order, which means the same resume could get a different overall score after a server restart. All five are fixed, and the test now holds them. A later audit added the substring-collision case: both implementations agreed, but both were wrong, which is exactly what a parity contract cannot catch on its own. |
| Hardening regressions | Done | `HttpHardeningTest`, `AuthEnumerationTest`, `SpaFallbackFilterPathTest`, `DownloadNamesTest`, `FileExtractionServiceSignatureTest`, `EvaluationUtilsEmailTest`, `EvaluationUtilsTest`, `OneTimeCodeServiceLoggingTest`, `ResumeEditGuardTest`, `ResumeEditFallbackTest`, `AiRateLimitFilterTest`, `EvaluationFileControllerTest`, `DocumentGenerationControllerTest` - each named for an observed failure or a concrete boundary rather than an imagined one. |
| Sourcing | Done | `SourcingClientTest` parses Greenhouse, Lever and Ashby fixtures; `SourcingServiceTest` pins upsert, dedupe and deactivate semantics; `SourcingTest` covers auth, save-without-resume, the `hasResume` status flag that disables matching, scoring into the tracker, threshold saving, a confidently cross-family title skipped with its score and reason, remembered skips and only-skips re-scoring; `RoleFamilyTest` pins the classifier, including the recruiting title that slipped through a live run. Live refresh read 6/6 boards (1,428 postings seen, 758 active); a live re-score of the three newest unmatched roles skipped finance 73, operations 78 and sales 67 with reasons, saving none; and the rendered Sourcing and Account pages were checked against that data. |
| Suggestion feedback | Done | `SuggestionFeedbackControllerTest` covers authentication, consent gating, an unreviewable `MATCHED` tier, an empty body and the unconsented `recorded: false` answer. `ResumeCorpusStoreTest` proves the rows land in `suggestion-feedback-YYYY-MM/`, carry the consent version and posting context, stay out of `readKeywordObservations()`, and disappear on account deletion. `tools/feedback-summary.test.mjs` (run by `npm run test:tools`) pins the operator summary: it reads only the feedback directories, applies the retention window, and refuses to count an expired, malformed or unreviewable row as a decision. |
| Frontend | Build clean | `tsc` and `vite build`, 76 modules. The entry chunk is 522 kB (152 kB gzip) and trips Vite's 500 kB advisory; it is one chunk by design because the app is a single page, and it is a warning rather than a failure. |
| Score stability under a hostile input | Done | The 100 KB timing probe above is the regression for the quadratic pattern. |
| Coverage measurement | **Not built** | No threshold is asserted, because a number that is enforced invites writing tests for the number. |
| Browser/end-to-end automation | Public smoke suite | `npm run test:e2e` builds the site, serves it with `vite preview` and runs a committed Playwright suite against that production build. It covers the public navigation that has broken before: About from the nav and footer, DPA from the footer, `/about-us`, the mobile menu, and Method hash links, plus the About audience cards and FAQ. It runs in CI on every push to `main` and every pull request. Deeper account, sourcing, tracker and saved-report flows were checked against the running API and rendered DOM during the engineering review; the extension's real worker and popup still cannot be installed in this environment. |

## The optional AI editor

The AI path is off unless an operator configures a provider, and nearly everything
about it is a deliberate refusal: it is the one place where a language model
decides what a document says, so the design question is what it is allowed to
decide.

| Concern | Status | What it is |
| --- | --- | --- |
| Nothing leaves the machine by default | Done | No provider, no request. `GET /api/config` reports `aiEditor`, and the page disables both AI buttons rather than offering one that can only fail. |
| The model is not trusted to mark its own work | Added | It is asked to return the resume unchanged with every addition in `[brackets]`. `ResumeEditGuard` then removes the bracketed spans and requires everything left to be built from words the resume already used, with none of them missing. A draft that reworded the resume or added a sentence outside the brackets is discarded. |
| Why a guard rather than a better prompt | Observed, then fixed | Live on Groq, the editor bracketed the skill names and left the invented work around them unmarked — "deployed the service on a Kubernetes [Kubernetes] cluster using Helm charts, with infrastructure provisioned via Terraform [Terraform]". The panel promises "Insertions marked in [brackets]"; anyone scanning for brackets would have missed the invention. The prompt now states the contract, and the guard enforces it instead of assuming it. |
| Markdown | Added | Models answer in markdown — `**bold**`, `###` headings, `---` rules — while a resume is plain text, and this application runs its own ATS checks on that text. The sanitiser unwraps a code fence, drops a chat opener, and strips the markup. |
| A discarded draft is still an answer | Added | The endpoint falls back to the deterministic editor, whose work is truthful by construction, and returns `fallback: true` with a `note` explaining what the model did. The panel retitles itself **Automatic edit (AI draft discarded)**. A panel headed "AI-edited resume" holding the local editor's output would be a lie about its own provenance. |
| A provider named in a guide | Found stale | The README's Groq example named `llama-3.3-70b-versatile`, which Groq no longer serves. The model is now chosen by asking `GET /models` with the key — which is what the README told you to do, one paragraph below its own example. |
| Provider calls are bounded | Done | The two AI routes require their fields and use bounded DTOs. The editor caps the combined prompt at 40,000 characters, rejects an oversized request before calling the provider, and has a separate 30-per-hour per-IP budget. An unconfigured provider is a 503. The edit path asks for temperature 0, because the same input should not produce a different draft each time. |
| Short skills are not exempt | Added | The guard originally compared words of four characters or more, so an unmarked `AWS`, `SQL`, `Go` or `RAG` could pass. It now compares tokens of two characters or more against a function-word list; a bracketed short skill is still an allowed, marked addition. |
| A provider failure is not a server bug | Fixed | An unconfigured editor used to reach the catch-all and return 500 from the suggestion endpoint. It now returns 503, and an oversized prompt returns 400 with a message the caller can act on. |

## Model training and self-improvement

Researched in October 2026; **offline harness built**, with an opt-in advisory
sidecar. The sidecar is not part of the default deployment.

- **Groq** exposes `/v1/fine_tunings` in its API reference, but the fine-tuning
  section is marked **closed beta**. Creating a LoRA job needs an `input_file_id`,
  a `base_model`, and access arranged through contact/sales. A free Groq key is
  not a training path. <https://console.groq.com/docs/models>
- **OpenAI** still documents supervised and reinforcement fine-tuning, but parts
  of the platform tooling are being moved to a legacy surface. Even where it is
  available, it is a hosted service with its own data-retention terms.
- **Locally**, the harness now exists in `ml/`. It generates synthetic
  resume/posting pairs, labels them with `src/lib/evaluate.ts` through Vite SSR,
  and fine-tunes `cross-encoder/ms-marco-MiniLM-L-6-v2` (~22M parameters) with a
  reinitialized linear regression head. The GTX 1660 Ti path uses fp16, batch 8,
  gradient accumulation 4, and max length 512. The commands are
  `npm run ml:generate`, `npm run ml:setup`, `npm run ml:smoke`,
  `npm run ml:train`, `npm run ml:evaluate`, and `npm run ml:serve`.
- **First full run.** Three epochs finished in about 7.4 minutes on the GTX
  1660 Ti. On the held-out test split (n=200) the model reached MAE 6.60, RMSE
  8.33, Pearson 0.739, Spearman 0.746, within-5 0.46, within-10 0.79, and
  verdict accuracy 0.535. The best validation epoch reached MAE 5.44 and
  Spearman 0.791. These are agreement with the deterministic teacher on unseen
  synthetic job groups, not hiring quality. The 53.5% verdict agreement is not
  good enough to rank or replace production results, so the checkpoint is not a
  default dependency. It can be enabled as an advisory second opinion instead.
- **Online, but advisory.** `ml/serve.py` exposes `GET /health` and
  `POST /score` on `127.0.0.1:8090` by default. `RerankerService` calls it only
  when `RERANKER_ENABLED=true`, with a timeout and a character ceiling. Any
  failure is fail-open. `EvaluationReport.reranker` is optional; the report's
  `overall` and `verdict` never change, and the UI labels the signal
  experimental. The sidecar does not log or persist request bodies and does not
  train on requests. The checkpoint is not in the default Docker image; run the
  sidecar on the host or a private network and point `RERANKER_URL` at it.
- **Human feedback, kept but not trained on.** The editor can record what a
  person did with a `VERIFIED` or `SUGGESTED` term — accepted it, rejected it, or
  changed it before use — in its own consent-gated `suggestion-feedback-YYYY-MM/`
  stream. It is outcome evidence about the panel, not score-lift evidence, and
  nothing in `ml/` reads it. Turning it into a training set would need the same
  privacy and governance decision as any other customer data, so it stays
  collected-and-unused until that decision is made deliberately.
- **Why a reranker rather than a generative editor.** The model predicts a fit
  score; it never writes resume text. A generative self-training loop would put
  the no-invention promise at risk and would need a larger model and a much
  stronger evaluation. The 22M cross-encoder fits 6 GB and leaves the
  deterministic editor and `ResumeEditGuard` untouched.
- **The label is the teacher, not ground truth.** Synthetic pairs are split by
  job group. Test metrics measure agreement with the deterministic scorer on
  unseen synthetic postings, not hiring quality. The dataset card in
  `ml/DATASET.md` records the label range and the template/teacher biases.

A production loop that feeds itself different customer resumes and trains on the
results would learn the deterministic scorer's biases, not ground truth, and it
would put customer resumes into training data. We are not doing that without a
privacy and data-governance decision. The built harness trains offline on
synthetic resumes, keeps the scorer as the label and the guard, and uses a small
reranker rather than a generative editor. The online sidecar is opt-in, advisory,
and fail-open; it does not feed requests back into training. A production ranking
use would still need human-reviewed pairs and calibration. The product's promise
is that it never invents experience; a self-training loop that drifts would break
that promise faster than it improves a score.

## Known residual risks

Written down rather than hidden. None of these is a surprise waiting to be
discovered:

1. **A timing side-channel on the mail-sending endpoints.** `/send-verification` and
   `/forgot-password` return identical bodies, but only actually send mail for an
   address that has an account, and an SMTP round trip takes measurably longer than
   not making one. Response timing therefore leaks whether a given address is
   registered and unverified. Closing it properly means queueing the send and
   answering immediately, which is a mail subsystem this deployment does not have.
   The bodies and statuses are uninformative, the endpoints are rate limited, and
   the leak is "does this address have an account here" rather than anything in the
   account.
2. **The rate limiter counts per process.** It stops a focused attack against one
   instance and does not stop a distributed one. It would need shared storage to
   hold across replicas.
3. **No second factor.** A password and control of the mailbox are the whole of it.
4. **Two unreachable Spring advisories.** Explained under dependencies.
5. **The operating-system packages in the base image** are not scanned by
   `check-dependencies`.
6. **The H2 fallback is still single-writer.** It remains for tests and a
   zero-setup start, but local development and production now run PostgreSQL.
   `ProductionGuard` still refuses to start `prod` on H2, and the fallback is not
   a deployment database.
7. **The deployed instance still needs its own `JWT_SECRET`.** The local
   `java-backend/.env` now carries a generated 32-byte key instead of the
   placeholder, so the committed default is no longer in use here. Production
   needs a *different* one in the host's environment: the file is local, and a
   secret shared between a laptop and a deployment is not a secret. `ProductionGuard`
   is what stops either place shipping the placeholder.
8. **The AI guard checks marking, not truth.** `ResumeEditGuard` can prove that
   nothing was added outside a bracket. It cannot know whether a bracketed
   insertion is true — a confident phrase the model invented passes, and the panel
   says as much. This is not a gap to close but the boundary of the tool:
   whether the applicant ran Terraform is a fact only the applicant has. The guard
   makes the model's additions impossible to miss; reading them is still the
   user's job.
9. **A reported submission is an attestation.** `POST /api/applications/{id}/submitted`
   records what the customer's browser says happened. The server cannot observe
   the employer's form, so it cannot prove a submission took place — only that
   the account holder reported one for their own role. The run's history shows
   the packet that was approved and the state changes around it; verifying the
   employer received it is outside this system.
10. **Unattended automation is the same attestation without a person present.**
    The engine prepares and authorises packets under a standing instruction, and
    the browser reports back. The server still cannot see the form. What is new
    is that nobody necessarily reads a packet before it goes, so a bad resume, a
    stale answer or a mismatched form is discovered later, if at all. The
    design narrows the blast radius rather than removing the risk: automation is
    off until explicitly enabled, only roles at or above the fit threshold are
    considered, each role is attempted once, a daily ceiling spreads the
    allowance, and only the customer's own browser executes the form. It does
    not make the packet's contents verified.
11. **The executor is a DOM heuristic.** `extension/filler.js` matches fields by
    label, name, placeholder and autocomplete text, and fills only answers the
    customer wrote down. A form that labels a field unusually, or that asks a
    question this vocabulary does not cover, is blocked rather than guessed at;
    but a field that is misread can receive the wrong *saved* answer (a company
    website mistaken for a personal one, say). The guardrails are that it never
    invents a value, never ticks consent, never answers demographic questions,
    checks every visible required field before clicking submit, and reports
    `blocked` for a CAPTCHA or a multi-step form. It scopes itself to one form —
    a résumé upload, or two identity fields and an application-shaped submit —
    so a header search or footer newsletter is not filled, and a footer's
    required field cannot block the application. A submission is counted only
    when the confirmation is new after the click — success text that was not on
    the page before, or a new confirmation URL — so a posting that already says
    "thank you" cannot spend quota. It is still a heuristic: checked against a
    mock form and unit cases, not against every ATS. A wrong submission is the
    customer's to notice, and the packet it sent is recorded.
12. **The extension asks for broad host permissions.** An employer's form can be
    on any origin, so the unpacked build declares `http://*/*` and `https://*/*`
    and injects the filler on demand. The extension has no remote code, no
    analytics and no third-party script; its only network calls go to the
    configured Pelagic API, and its token is in memory-only extension storage.
    A store build should still narrow this to an allowlist or optional
    per-origin grants, because a broad grant is a broad grant even when the code
    is honest. The API's CORS allow-list accepts `chrome-extension://*` for the
    same reason the extension exists; that is not an authorization grant — every
    request still needs the account's bearer token — and without it the
    executor's calls are refused before they reach a controller.
13. **Plan assignment is a database column, not a checkout.** Billing is not
    connected, so `STARTER` and `PRO` are entitlements an operator grants with
    `tools/set-plan.ps1`, not something a customer can buy from the product yet.
    The pricing page says so rather than showing a card form that would fail.
14. **Sourcing depends on third-party boards.** Greenhouse, Lever and Ashby can
    be slow, rate-limited, paginated differently, or briefly unavailable, and a
    board is capped at the newest 250 postings. A partial refresh is reported as
    partial rather than retried into a failure, and a truncated response does not
    deactivate rows it did not include. The feed is a point-in-time cache: it
    says what the board listed at the last read, not that a posting is still open
    at the moment a person clicks save.
15. **The sourcing refresh is a shared, single-instance resource.** Any signed-in
    account can trigger one, bounded by a process-local lock and a five-minute
    cooldown; the scheduler uses the same lock. There is no admin-only refresh.
    Several replicas would each run their own scheduler and cooldown until both
    are moved to shared storage. The feed itself is global and only contains
    public posting data; the match decisions are per-account and cascade.
16. **Match quality is still lexical, with one extra title guard.** The live check
    saved product-manager roles for a search-ML resume at 73, so sourcing now
    skips a role when the title and every title-like line in the resume belong to
    confidently different families, keeping the score and a visible reason. The
    classifier is deliberately conservative: an ambiguous title such as
    "Product Builder" is left to the score, a resume listing both families can
    match either, and an explicit save bypasses the guard. That fixes the obvious
    false positive, not the underlying lexical limit; adjacent roles with
    overlapping vocabulary can still clear the threshold. Lowering the threshold
    raises volume and false positives together; raising it hides roles the person
    might have wanted.

17. **The optional sidecar sees the documents it scores.** When
    `RERANKER_ENABLED=true`, the resume and posting text are sent to the model
    service for that request. It is loopback by default, can require a bearer
    token, and does not persist or train on the text; keeping it on a private
    network is the operator's responsibility. The feature is off by default, and
    a failure leaves the deterministic report unchanged.

## What was changed during this review

For anyone comparing against an earlier build:

- Added: `RequestSizeLimitFilter`, `RateLimitFilter`'s bucket bound, `DownloadNames`,
  `InputLimits`, `AuditLog`, `ProductionGuard`, `SpaFallbackFilter.clean()`,
  `ResumeEditGuard`, magic-byte upload checks, the content security policy and the
  rest of the header set, `ScoringParityTest`, `tools/check-dependencies.mjs`,
  `tools/check-secrets.mjs`, `tools/generate-scoring-golden.mjs`, resume versions,
  application runs, the automation engine (`SubscriptionService`,
  `AutomationService`, `AutomationScheduler`), the per-candidate transaction
  boundary that keeps one unusable role from discarding a whole sweep, the
  application profile (`V9`, `ApplicationProfileService`, the Account panel), the
  sourcing feed (`V10`, Greenhouse/Lever/Ashby clients, `SourcingService`, the
  scheduler, the `/sourcing` page), the Account resume panel that writes the
  existing resume routes, the Manifest V3 executor in `extension/` (claim loop,
  filler, popup, and a mock ATS harness), `V11`'s applied-at backfill,
  `flyway-database-postgresql`, the private PostgreSQL start/stop scripts, the
  H2-to-PostgreSQL copy helper, the operator plan-assignment command, the pricing
  page aligned to the real Free/Starter/Pro allowances, the dependency
  checker's exact-version allow-list, and the optional advisory reranker
  (`ml/serve.py`, `RerankerService`, `EvaluationReport.reranker`, and the
  experimental report panel), the optional sidecar container profile
  (`ml/Dockerfile`, `docker-compose.reranker-gpu.yml`).
- Fixed: account enumeration on five endpoints; login timing; a live verification
  code written to the log on a mail failure; a quadratic email pattern that stalled
  the scorer for 85 seconds; a null seniority that turned a 400 into a 500; internal
  exception text echoed to callers; a wildcard `@CrossOrigin` contradicting the
  allow-list; a download header that was not an attachment and could not carry a
  real filename; unbounded passwords and emails; missing-parameter and wrong-method
  requests answered as 500s; a non-deterministic seniority rank; five
  TypeScript-versus-Java scoring divergences; a form label that wrapped its
  control being read together with the control's own option text, so a "How did
  you hear about us?" select was misclassified as the LinkedIn field; and an AI
  editor that presented invented work as unmarked resume text.
- Updated: Spring Boot 3.2.0 → 3.5.16, PDFBox 2.0.29 → 2.0.37, POI 5.2.5 → 5.4.1,
  five BOM overrides for advisories (all listed in `java-backend/pom.xml`), and
  Vite 7.3.6 → 7.3.7 for the launch-editor and dev-middleware advisories.
- Removed: the `@CrossOrigin(origins = "*")` annotation, and the log fallback for a
  failed code email.
