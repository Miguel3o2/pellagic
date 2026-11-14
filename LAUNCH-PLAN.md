# Pelagic — 45-Day Launch & Fundraising Plan

> Internal document. Do not publish. If this repository is ever made public,
> move this file out first.

**Owner:** Umar  
**Start:** Day 0 = 2026-11-06 (confirmed)  
**Horizon:** 45 days to a launch + a fundable evidence pack  
**Goal:** A live product with paying users and a warm investor pipeline — not a
feature-complete demo.

---

## Progress log

### 2026-11-05 — production readiness started

- [x] Audited the deploy path; findings are in `PRODUCTION-READINESS.md`.
- [x] Added `.env.production.example` with every runtime and build-time value.
- [x] Added `npm run check:production-env` and 14 tests for it.
- [x] Fixed the Dockerfile so `VITE_*` values can be passed as build args.
- [x] Hardened `.dockerignore` to exclude every `.env*` file and internal docs.
- [x] Added a Docker image build job to CI.
- [x] Frontend build, tool tests, secret scan, and dependency scan pass.
- [x] Backend test suite re-run: 355 pass.
- [x] Docker image build verified locally; the image boots on PostgreSQL 16,
      passes the production guard, serves the SPA, and reports healthy.
- [x] Committed and pushed as `a7ba752`.

### 2026-11-06 — Week 0 started

- [x] Inputs confirmed: full-time (40+ hours/week), 3–6 months runway, nothing
      deployed, pre-seed raise under $500k.
- [ ] Traction was not answered; planning assumes none until confirmed.
- [x] Calendar fixed: Day 0 = 2026-11-06; Day 45 = 2026-12-21; Day 60 =
      2027-01-05.
- [x] Week 0 brief created in `WEEK-0-BRIEF.md`.
- [x] Preflight now catches a frontend origin missing from the allow-list, a
      local or malformed `MAIL_FROM`, an invalid corpus key, a Stripe test key,
      and a remote database URL without `sslmode`. 33 tool tests pass.
- [x] Added `LEGAL-COUNSEL-BRIEF.md` and `DEPLOY-RENDER.md`; the Week 0 brief
      links to both and lists the items skipped until pay or other people are
      available.
- [x] Product direction recorded: an AI application composer will tailor the
      resume and draft answers to the job’s free-text questions during a session.
      Default is prepare + review; unattended submission is a later allowlisted
      mode. Spec in `AUTONOMOUS-APPLICATIONS.md`; counsel brief updated.
- [x] Decisions recorded: prepare + review; evidence-bound resume edits; the AI
      may draft all questions, including sensitive/legal, with explicit per-item
      confirmation. No silent legal attestations. See
      `AUTONOMOUS-APPLICATIONS.md`.
- [x] Guardrail policy layer implemented: deterministic question classifier,
      evidence-bound resume/answer validator, conservative submit policy, and a
      fake AI provider for tests. Sensitive/legal questions require explicit
      per-item confirmation; legal attestations are never auto-checked.
- [ ] Still open: rollout scope (design partners/allowlist first) and the AI
      provider/cost cap.

### 2026-11-09 — Day 3 gate: AI application session is review-ready

- [x] Composer backend: `ApplicationComposer`, `AIProvider`,
      `OpenAiCompatibleProvider`, `ComposerProperties`, `QuestionBank`,
      evidence-bound `PacketChange`/answers, and an all-or-nothing fallback.
      Committed as `9f87bc9`.
- [x] Review gate: `POST /api/automation/tasks/{id}/approve` accepts
      `{"confirmedAnswers":[0,2]}`. Confirming re-freezes the packet and replaces
      the run hash; an unconfirmed sensitive or legal answer blocks release.
- [x] Review drawer: composition status, flags, validation violations, resume
      diff, answer evidence/confidence, and per-item confirmation checkboxes.
- [x] Extension: extracts visible questions, fills frozen packet answers before
      profile values, never clicks a legal checkbox, blocks on an unconfirmed
      sensitive answer, and blocks on a required legal checkbox. The decision is
      a pure `answerAction` function.
- [x] Tests: 420 backend (10 new composer, 1 new confirmation gate), 21
      extension, 37 tool tests; frontend build passes.
- [x] `AUTONOMOUS-APPLICATIONS.md` updated with the implemented slice.
- [ ] Day 3 infrastructure, legal, and user-call items remain open because they
      require paid accounts, counsel, or other people. They stay on the tracker
      as reminders; no engineering work is waiting on them.

### 2026-11-10 — Day 4: read-only run history and AI cost ledger

- [x] `/dashboard/audit` lists every run newest first, with state filters and a
      detail drawer for the frozen packet hash, composition metadata, answer
      confirmations, timeline events and browser outcome.
- [x] It reads the existing `GET /api/applications`,
      `GET /api/applications/{id}` and `GET /api/applications/{id}/events`
      endpoints. No mutation path was added.
- [x] `V17__ai_composition_usage.sql` adds an account-scoped cost ledger for
      every COMPOSED or FALLBACK attempt. `GET /api/applications/costs` returns
      all-time/month totals and the latest 20 rows; `/dashboard/audit` shows the
      same summary and recent attempts.
- [x] The ledger records known token estimates and marks a provider failure as
      unknown rather than zero. It is separate from `application_usage`, so a
      failed draft never consumes a plan allowance.
- [x] The page is read-only: approval and skipping stay on
      `/dashboard/automation`, so the review gate and frozen-packet guarantees
      are unchanged.
- [x] Tests: 427 backend, 21 extension, 38 tool tests; frontend build passes;
      `check:secrets` and `check:dependencies` are clean.

### 2026-11-11 — Day 5: direct job search, import/capture, and more live sources

- [x] `/jobs` is the authenticated job-search destination; `/tracker` is the
      pipeline with list/board views, search, stats, applied dates, notes, and
      status changes. The old demo library moved to `/role-library`, and
      `/sourcing` redirects to `/jobs`.
- [x] CSV/JSON import and user-initiated page capture from LinkedIn, Indeed,
      Glassdoor, JobStreet, and other sites. Imported rows use the same tracker
      save path, so the 500-role cap and URL deduplication apply; an existing
      `APPLIED`/`INTERVIEWING` row is not reset to `SAVED`. Committed as
      `4a98125`.
- [x] Added public feeds Remote OK, Remotive, and Arbeitnow. They need no key,
      are enabled by default, and refresh on the existing schedule.
- [x] Added keyed saved-search adapters for Adzuna, Jooble, and Careerjet behind
      `SOURCING_ADZUNA_*`, `SOURCING_JOOBLE_*`, and `SOURCING_CAREERJET_*`.
      A keyed board without its key is reported as a failed board and does not
      stop the rest of the refresh. Jooble and Careerjet return snippets rather
      than full postings; the stored text is exactly what the provider supplied.
- [x] Live scheduled refresh verified: 9/9 boards succeeded, 0 errors, 362
      created, 767 updated, 0 deactivated. PostgreSQL holds 250 Arbeitnow, 99
      Remote OK, and 13 Remotive postings; no new row is missing its title,
      company, URL, description, or posted date.
- [x] Tests: 445 backend, 38 tool tests; frontend build passes; `check:secrets`
      and `check:dependencies` are clean. The keyed adapters are fixture-tested
      until real Adzuna/Jooble/Careerjet keys are available.
- [ ] Day 10 gate remains at risk because nothing is deployed. The next
      unblocked work is the deployment smoke test, backup/restore drill,
      monitoring configuration, and the production secrets/legal details.

### 2026-11-11 — Day 10 track: readiness, smoke test, and restore drill

- [x] Split health into liveness (`/api/health`) and database readiness
      (`/api/health/ready`). Readiness runs `select 1` and returns `503` with
      `"database":"down"` when the database cannot answer. Render should keep
      the liveness path; the external uptime monitor should watch readiness.
- [x] Added a read-only deployment smoke test (`npm run smoke:deploy`) with
      optional `SMOKE_EMAIL`/`SMOKE_PASSWORD` checks. The local run passed 14
      checks with the authenticated checks skipped.
- [x] Added a backup/restore drill (`npm run backup:drill`): dump, restore into
      a scratch database, compare every public table's row count, drop the
      scratch database. Local result: 15 tables, every row count matches, 3.0 s.
- [x] The production preflight now refuses a keyed Adzuna, Jooble, or Careerjet
      board without its credential, and warns about unused credentials.
- [x] Wrote `BACKUP-RESTORE.md` and `MONITORING.md`; updated
      `PRODUCTION-READINESS.md`, `DEPLOY-RENDER.md`, and `README.md`.
- [x] Tests: 448 backend, 50 tool tests; `npm run build`, `check:secrets`, and
      `check:dependencies` pass. Committed as `97143e6`.
- [ ] Day 10 (2026-11-16) is still blocked by external accounts and legal
      details: domain/host, managed PostgreSQL, real mail with SPF/DKIM/DMARC,
      a private JWT secret, live Stripe, monitoring/alert routing, and the 10
      legal placeholders. The code-side gate is now executable; the external
      gate is not.

### 2026-11-12 — Day 6: in-page job panel for user-clicked postings

- [x] Added `extension/panel-core.js` and `extension/job-panel.js`. The panel
      shows title, company, location, source, posted date and the easy-apply
      label in a shadow-DOM card, and saves with one press.
- [x] On LinkedIn, Indeed, Glassdoor, JobStreet and common ATS hosts, the full
      panel opens after a click on a job card. On a single posting it first shows
      a small **Pelagic** launcher, so the page is not covered before the person
      asks. The toolbar and the right-click **Show Pelagic job panel** action
      cover sites outside the built-in list.
- [x] The panel reuses `PelagicCapture.extract()` and the existing
      `POST /api/tracker/import` path. It omits `status`, so an existing
      `APPLIED`/`INTERVIEWING` row is not reset to `SAVED`; the 500-role cap and
      URL deduplication still apply. Easy apply stays a label; Pelagic does not
      auto-submit on a third-party board.
- [x] The declared content scripts are limited to named job boards and common
      ATS hosts. Every other origin is untouched until the person presses
      **Show job panel** or uses the context menu. No background crawl, no page
      collection, and nothing is sent until **Save to tracker** is pressed.
- [x] Added board-specific visible selectors for LinkedIn, Indeed, Glassdoor and
      JobStreet as a fallback when a details pane has no schema.org
      `JobPosting`. JSON-LD still wins when present.
- [x] Tests: 37 extension tests (11 new panel URL/draft rules), 3 new Playwright
      panel tests (launcher, card click, save payload, no-JSON-LD fallback), and
      the full 17-test e2e suite pass. `npm run build` and
      `npm run check:secrets` pass. Committed as `f9d01a2`.
- [ ] Real Chrome/Edge unpacked-extension verification on a live LinkedIn or
      Indeed posting is still pending; the current browser test injects the real
      content scripts into a LinkedIn-shaped fixture. There are still no
      LinkedIn/Indeed/Glassdoor/JobStreet rows in the feed because no compliant
      export or partner API access exists.

### 2026-11-12 — Day 6: trust advantages against auto-apply competitors

- [x] Review is now the enforced launch stance, not a default that a client can
      flip. `V19__review_gate_default.sql` moves existing rows behind the gate,
      `getOrCreate` starts new rows there, and
      `AUTOMATION_ALLOW_UNATTENDED=false` makes a request to turn review off
      return `409`. The dashboard shows review as required instead of offering a
      switch that cannot work.
- [x] Added in-app cancellation at period end. `POST /api/billing/cancel` asks
      Stripe to stop the next renewal, `V20__billing_cancellation.sql` stores the
      visible state and paid-period end, and Billing & plan shows the date access
      ends with a plain "no next charge" statement. A charge after cancellation
      is documented as a refund bug.
- [x] Added a trust summary to the frozen-packet drawer: evidence-backed edit
      count, whether an AI draft was refused, and how many sensitive or legal
      answers still need confirmation. The drawer already showed the diff and
      evidence; the summary makes the guarantee visible before release.
- [x] Added region examples to `/jobs` for the UK, EU, India, Gulf and US, with
      an explicit note that location is a text match and salary/currency/
      sponsorship are not converted or promised.
- [x] Added `TRUST-ADVANTAGES.md`: the four weaknesses, the matching mechanism,
      the proof, what we must not claim, and the metrics that show whether the
      wedge is working.
- [x] Tests: backend targeted suite (automation, billing, Stripe webhook) passes;
      frontend build passes; dashboard e2e updated for the review lock and trust
      summary. Full backend/e2e/secret checks run before push. Committed as
      `749c5ba`.
- [ ] Live Stripe cancellation still needs a test-mode checkout and webhook
      verification. The endpoint and state are unit-tested; the network path is
      not.
- [ ] No LinkedIn/Indeed/Glassdoor/JobStreet feed exists without a user export,
      capture, or partner access. The trust wedge does not change that sourcing
      blocker.

---

### 2026-11-13 — Day 7: Jooble live, Careerjet v4 wired

- [x] Jooble is live with five saved searches: UK software, UK data, Berlin,
      Amsterdam and India. Country-qualified locations replaced bare city names
      because `london` resolved to London, Kentucky and returned US postings.
      A live refresh produced 82 Jooble postings, all in the UK (37), Germany
      (20), India (13) and the Netherlands (11).
- [x] Fixed a real refresh bug the Jooble searches exposed: two saved searches
      can return the same posting, and the second insert violated the
      `(provider, external_id)` unique index, failing that board. A provider-wide
      id lookup now updates the row an earlier search inserted, and a refresh
      seen-set stops one search deactivating a posting another still returns.
      Two regression tests cover both directions.
- [x] Careerjet's current API is v4, not the legacy `affid` endpoint. The client
      now uses Basic auth (key as username), requires `user_ip`, `user_agent` and
      the registered `Referer`, and reports an unresolved location instead of an
      empty board. Ten adapter tests pass.
- [x] Verified: 457 backend tests, 0 failures; live refresh 14 of 14 boards
      succeeded with 0 errors. Committed as `b8befe4`.
- [ ] Careerjet is blocked until the publisher account allowlists the egress IP
      (`223.123.95.152` for the current connection) and the registered referer is
      supplied. Use a stable egress IP in production. Careerjet boards stay out of
      `SOURCING_BOARDS` until then, so the feed does not report permanent
      failures.
- [ ] Jooble has no meaningful Gulf engineering coverage: Dubai, UAE, Qatar and
      Saudi Arabia return 0 or unrelated roles. Gulf stays partial until another
      licensed source or employer feeds cover it.
- [ ] Adzuna is still on the waiting list; no Adzuna key is configured.

---

### 2026-11-14 — Day 8: faster first load, stated pay in the feed

- [x] Cut first-load weight without changing the product. Every route is now
      lazy-loaded (Home and Layout stay eager), React is split into a vendor
      chunk, and the render-blocking Google Fonts request is gone: Source Sans 3
      is self-hosted from `public/fonts` as one variable file. `/assets/**` is
      served with a one-year immutable cache and fonts for 30 days, while
      `index.html` stays uncached. Measured: initial JS 581 kB → 47 kB shell +
      255 kB vendor; FCP ~190 ms locally; no third-party font requests.
      Committed as `66aed6b`.
- [x] The feed now shows the pay a provider actually stated, and can filter by
      it. `V21__sourcing_salary.sql` adds the provider's wording, the stated
      range, its currency and period, and an annualised copy for comparison.
      Adzuna, Careerjet, Jooble, Lever, Remotive and Ashby map their own fields;
      Ashby is asked for compensation explicitly. A number is only stored when
      the provider names a currency and a pay period, and a minimum-salary filter
      requires an explicit currency. There is no currency conversion: hourly is
      multiplied by 2,080, monthly by 12, weekly by 52, daily by 260, and a GBP
      row is only compared with a GBP filter. `/jobs` shows a pay chip, a
      pay-currency and minimum-pay filter, and an "only roles that state pay"
      toggle.
- [x] Deliberately not used: Remote OK's `salary_min`/`salary_max` carry no
      currency or period and mix scales (`21`, `114000000`, `380000`), so they
      stay out. Greenhouse's list endpoint omits pay, and per-job
      `pay_transparency` calls were judged too expensive for the value.
- [x] Live check after the schema change: 14 of 14 boards refreshed (115 created,
      1,104 updated, 7 deactivated, 0 errors). 51 active postings carry pay
      wording; 17 name a currency (13 Ashby in USD, 4 Jooble in GBP); 37
      annualised. Jooble and Remotive rows whose text says only "$" stay
      display-only, which is the intended conservative outcome.
- [x] Verified: 469 backend tests across 65 classes, 17/17 e2e, 37/37 extension,
      and `npm run check` (build, secrets, dependency advisories). Committed as
      `5db4f8b`.
- [ ] Lever's Spotify board publishes no `salaryRange`, so the current Lever rows
      carry no pay; this is the employer's setting, not a parsing gap.
- [ ] Remaining Glassdoor gaps, in the agreed order: saved searches plus an email
      digest, cross-provider URL dedupe with report-expired, a company snapshot,
      and an interview log with outcome analytics.

---

### 2026-11-14 — Day 8: saved searches and the daily new-role email

- [x] `/jobs` can keep the filters currently in the form under a name, list
      them, apply one back to the feed, turn its email on or off, and delete it.
      `V22__saved_searches.sql` adds the table, scoped to an account with a
      cascade delete and a unique random digest token. An account can keep 20.
- [x] A saved search stores the raw filter values and reuses the feed's own
      normalisers, so it cannot hold a work mode, pay currency or date window
      the feed would reject. The name is the only required field; the rest is
      the feed's own validation.
- [x] The digest is one plain-text email per account per run, only to verified
      addresses, and only when at least one enabled search has postings newer
      than that search's `lastDigestAt` (or its creation, for a new search). It
      carries at most 5 jobs per search and says how many more there were.
- [x] `lastDigestAt` moves only after the mail channel accepts the message. The
      channel previously swallowed a send failure, so `OneTimeCodeService` now
      reports whether it delivered; a failed send leaves the clock alone and the
      next run retries the same window. The console fallback still counts as
      delivered, because with no mail server the console is the channel.
- [x] The scheduler is off by default (`SAVED_SEARCH_DIGEST_ENABLED=false`) so a
      local checkout pointed at real SMTP cannot email people. The default
      schedule is 07:30 UTC daily.
- [x] Unsubscribe is a public `POST /api/saved-searches/digest/unsubscribe`
      keyed by the search's random token. The email links to
      `/digest/unsubscribe`, and that page only posts when the person clicks, so
      a mail scanner that prefetches links cannot turn the email off. It turns
      off that search's email and keeps the search.
- [x] Verified: 481 backend tests across 67 classes, 21/21 e2e (4 new saved-search
      tests), 37/37 extension tests, `npm run check` and `check:secrets`. Live:
      `V22` applied, `GET /api/saved-searches` without a token returns 401, a bad
      unsubscribe token returns 404, and the unsubscribe page renders and posts
      on click. Committed as `57a49e9`.
- [ ] The digest stays off in production until the mail domain has SPF, DKIM and
      DMARC; a digest that lands in spam teaches people to distrust the sender.
      There is no per-account frequency control beyond the per-search on/off.
- [ ] Next gaps, in the agreed order: cross-provider URL dedupe with
      report-expired, a company snapshot, and an interview log with outcome
      analytics.

---

### 2026-11-14 — Day 8: duplicate postings and reported-closed roles

- [x] The feed now recognises the same posting arriving from two providers.
      `V23__sourcing_dedupe_and_reports.sql` adds `canonical_url` to
      `sourced_jobs` and a `sourced_job_reports` table. The feed offers one row
      per exact canonical URL, keeping the first-stored active row; the second
      copy stays in the table so its provider's refresh still updates it.
      Company-and-title matching is deliberately not used: 126 same-title pairs
      already exist inside one provider, and they are different locations, not
      duplicates.
- [x] The first canonical rule was wrong, and the live data caught it. Stripe's
      Greenhouse board publishes every posting as
      `https://stripe.com/jobs/search?gh_jid=...`, so stripping the whole query
      string merged 481 distinct Stripe roles into one feed row.
      `V24__canonical_url_keep_identity_params.sql` resets the column to a value
      that cannot merge anything, and the runtime rule now drops only tracking
      parameters (`utm_*`, `ref`, `gh_src`, and similar), sorts the rest,
      lowercases the host, and drops the fragment and trailing slashes. A missed
      duplicate is better than a hidden live role.
- [x] A posting can be reported as closed from its detail panel. The report is
      account-scoped: it hides the posting from that account's feed and from
      scoring, and the panel offers an undo. It does not close the posting for
      everyone; one person following a stale link is not evidence, and the
      provider's own refresh remains the authority.
- [x] Live check after `V24` and a full refresh: 14 of 14 boards, 0 errors,
      5 created, 1,214 updated, 2 deactivated. 481 Stripe rows carry 481
      distinct canonical URLs, 0 rows have a null canonical URL, and 0 active
      canonical groups remain (there are no exact cross-provider duplicates in
      the current feed).
- [x] Verified: 485 backend tests across 67 classes, 22/22 e2e (1 new report
      test), 37/37 extension tests, `npm run check` and `check:secrets`.
      Committed as `2085bb7`.
- [ ] The next gaps in the agreed order: a company snapshot panel, then an
      interview log with outcome analytics.

---

## 0. Assumptions (confirmed 2026-11-06)

- **Hours:** full-time, 40+ hours/week. The 45-day calendar applies as written.
- **Runway:** 3–6 months. The Day 45 gate is a hard decision point, not a soft
  checkpoint. If runway is closer to 3 months, do not extend the launch phase by
  30 days without cutting burn first.
- **Deployment:** nothing is deployed. Week 0 includes the first real deploy.
- **Traction:** not answered. Planning assumes none; if users, a waitlist, or
  design partners already exist, Week 2 becomes conversion rather than a
  cold-start launch.
- **Raise:** pre-seed under $500k. The target list is angels/operators plus a
  small number of pre-seed funds, not a broad fund process.
- **Product:** feature-complete enough to launch; production hardening is the
  remaining engineering work.
- **Budget:** small budget for contractors and infrastructure, not for a team.

If any of these change, the timeline changes. The biggest variable is hours per
week: below ~25 hours/week, double the calendar and keep the same order.

### Calendar

| Gate | Date | Week |
| --- | --- | --- |
| Day 0 — inputs confirmed | Fri 2026-11-06 | Week 0 |
| Day 3 — ICP, wedge, blocker list, accounts, 5 calls booked | Mon 2026-11-09 | Week 0 |
| Day 10 — a stranger completes the full flow | Mon 2026-11-16 | Week 1 |
| Day 24 — 20 activated, 3 paying | Mon 2026-11-30 | Week 3 |
| Day 45 — 5 paying, 25% week-1 retention, 2 testimonials | Mon 2026-12-21 | Week 6 |
| Day 60 — 20 conversations, 5 serious, 1 lead | Tue 2027-01-05 | Post-plan |

Week 2 is 2026-11-17 to 2026-11-23. Week 3 is 2026-11-24 to 2026-11-30. Week 4
is 2026-12-01 to 2026-12-07. Week 5 is 2026-12-08 to 2026-12-14. Week 6 is
2026-12-15 to 2026-12-21.

---

## 1. Definition of done (Day 45)

You are done with this phase when all of these are true:

- [ ] A public URL on a real domain, over HTTPS, with working signup and email
      verification.
- [ ] A stranger can sign up, verify, evaluate a resume, edit it, pay, and cancel
      without you touching anything.
- [ ] Stripe is live (or manual invoicing is in place) and at least one real
      customer has paid.
- [ ] 20–50 activated users; **5 paying customers** or signed pilots.
- [ ] Week-1 return rate of at least 25% among activated users.
- [ ] Two testimonials or case studies you can quote.
- [ ] Unit economics written down: cost per evaluation, cost per AI edit, gross
      margin at $19 and $79.
- [ ] A one-page investor memo, a 10-slide deck, and a target list of 30–40
      investors with warm paths.
- [ ] Basic diligence hygiene: entity, IP assignment, cap table, refund policy,
      privacy/DPA contact, counsel review of the legal drafts.
- [ ] A decision on the first hire: one GTM person, or no hire yet.

If you hit 5 paying users and 25% week-1 retention, start the raise. If you do
not, extend the launch phase by 30 days and do not start a formal raise.

---

## 2. The one metric per week

Do not track everything. Track one number per week and one guardrail.

| Week | Primary metric | Target | Guardrail |
| --- | --- | --- | --- |
| 0 | Production blockers closed | 100% | No new features |
| 1 | Public launch works end-to-end | 1 stranger completes the flow | No broken signup |
| 2 | Activated users | 20 | Activation rate ≥ 40% |
| 3 | Paying customers | 3 | Refund rate = 0 |
| 4 | Week-1 return rate | ≥ 25% | 5 paying customers |
| 5 | Investor assets ready | Memo + deck + list | No outreach before this |
| 6 | Warm investor conversations | 20 | 5 serious, 1 lead |

**Activated user** = signed up, verified, and completed at least one evaluation
against their own resume and a real posting.

---

## 3. Workstreams

### A. Production readiness

The README already lists the blockers. This is the sequence:

1. **Database:** managed PostgreSQL; run Flyway migrations; verify a clean boot.
2. **Secrets:** private `JWT_SECRET` (≥ 32 bytes), production-only values.
3. **Mail:** SendGrid or Postmark; verify SPF, DKIM, and DMARC; test signup,
   verification, password reset, and account deletion.
4. **Domain + HTTPS:** `APP_FRONTEND_URL`, `APP_ALLOWED_ORIGINS`, SPA rewrite,
   `/api/health` reachable.
5. **`prod` profile:** `SPRING_PROFILES_ACTIVE=prod`; confirm the startup checks
   pass rather than being bypassed.
6. **Stripe:** create products/prices, set the secret key and webhook secret,
   register the deployed webhook, test checkout, renewal, cancellation, and the
   customer portal with test cards. Then switch to live keys.
7. **Backups:** daily database snapshots; do one restore drill and time it.
8. **Monitoring:** uptime check on `/api/health`, error alerts, log retention.
9. **Legal:** entity details, jurisdiction, contact address, refund position,
   controller/processor roles; counsel review.
10. **Analytics:** either set `VITE_POSTHOG_KEY` or accept server-side aggregate
    counts. Do not weaken the consent default to get numbers.

**Acceptance:** a person you have never met can complete the full flow from a
cold link.

### B. Go-to-market

Pick one beachhead. Do not launch to “everyone who wants a job.”

Recommended starting point: **mid-level software engineers applying to 20+ roles
per month**. They have high volume, understand the value of fit scoring, and are
reachable in communities you can name.

Launch offer:

- Free: one honest evaluation, samples, tracker.
- Starter: $19/month (or a founding-member annual discount).
- Pro: $79/month for high-volume applicants.
- Do not discount below the point where support and AI costs erase the margin.

Channels, in order of expected return:

1. **Warm network** — 1:1 messages, not a mass email.
2. **5–10 design partners** — white-glove onboarding in exchange for feedback
   and a testimonial.
3. **2–3 communities** where you are already a participant — share a real
   result, not a link dump.
4. **One data-driven content piece** — e.g. “we scored N real resumes against
   the same posting; here is what separated the ones that advanced.”
5. **Career coaches / bootcamps / alumni groups** — a partner who already has
   the audience.

Avoid: paid ads before retention is proven; cold DMs at volume; posting the same
link across subreddits.

### C. Fundraising

Do not start with a deck. Start with a one-page memo:

1. Problem (specific, personal, expensive).
2. Wedge (why this entry point, why now).
3. What you built (demo link).
4. Early signal (users, retention, revenue, quotes).
5. Business model and unit economics.
6. Competition and why you win.
7. Team.
8. Ask and use of funds.

Then a 10-slide deck: title, problem, insight, product, demo, traction, market,
business model, competition, team, ask.

Target list (30–40 names):

- 15–20 angels/operators in HR tech, recruiting, future of work, or developer
  tools.
- 10–15 pre-seed funds with a future-of-work or prosumer thesis.
- 3–5 accelerators only if the terms and timing fit.

Outreach rules:

- Warm intro first; cold only when there is no path.
- Personalize every message with one specific reason you are writing to them.
- Link to a 60–90 second demo; do not attach a deck to the first email.
- Ask for a conversation, not money, in the first message.
- Track every touch in a sheet; follow up three times, then stop.
- Do not announce “we are raising” until you have a lead or a clear process.

### D. Team, legal, and operations

- **No engineering hires before Day 30.** The bottleneck is distribution.
- **One contractor maximum** before launch, and only for a specific blocker you
  cannot clear in a week (security review, infra, a single integration).
- **GTM hire decision at Day 45.** If there are paying users and a repeatable
  funnel, hire one GTM/growth person on a 90-day contract with a number to hit.
  If not, do not hire; fix the funnel first.
- **Technical cofounder** only if they bring commitment plus a capability you
  genuinely lack (ML/infra or distribution), with vesting and a written split.
- **Open-source contributors:** none on the core. If you want community, split
  out a narrow, non-core repo.
- **Hygiene:** IP assignment, contractor agreements, vesting, least-privilege
  repo access, 2FA, secrets in a manager rather than `.env` files.

---

## 4. Week-by-week

### Week 0 (Days 1–3): Baseline and decisions

- [ ] Write the ICP and wedge in one sentence each.
- [ ] Walk the README “Before you ship” checklist and list every blocker with an
      owner and a date.
- [ ] Create accounts: domain, mail provider, hosting, managed Postgres, Stripe,
      uptime monitor, error tracking.
- [ ] Set up the metrics sheet (the table in section 2).
- [ ] Decide the launch offer and the founding-member price.
- [ ] Book 5 user calls for Week 2.
- [ ] Start the entity/counsel conversation; do not wait for launch.

**Acceptance:** a one-page launch brief and a dated blocker list.

### Week 1 (Days 4–10): Production readiness

- [ ] Provision Postgres and run migrations.
- [ ] Set production secrets and `SPRING_PROFILES_ACTIVE=prod`.
- [ ] Configure mail; verify SPF/DKIM/DMARC; test every email path.
- [ ] Deploy the Docker image; HTTPS, SPA rewrite, `/api/health`.
- [ ] Stripe products, prices, webhook, checkout, portal, cancellation.
- [ ] Backups + one restore drill.
- [ ] Uptime and error alerts.
- [ ] Legal pages with real details.
- [ ] Full smoke test from a clean browser.

**Acceptance:** a stranger completes signup → verify → evaluate → edit → pay →
cancel.

### Week 2 (Days 11–17): Soft launch

- [ ] Onboard 5 design partners personally.
- [ ] Launch to warm network and 2–3 communities. Use the wording in
      `PRODUCT-EXPLAINER.md`; record which sentence gets a reply.
- [ ] Run 10 user calls; record where they hesitate.
- [ ] Instrument the funnel: visit → signup → verify → first evaluation →
      second evaluation → paid.
- [ ] Fix the top three activation blockers.
- [ ] Publish the first “how it works” post or demo video.

**Acceptance:** 20 activated users, 10 calls, a funnel you can read.

### Week 3 (Days 18–24): Activation and first revenue

- [ ] Add a 3-email onboarding sequence.
- [ ] Reduce time-to-first-value to under 10 minutes.
- [ ] Ask 10 activated users to pay; make the ask explicit.
- [ ] Offer founding-member pricing if needed, with a clear end date.
- [ ] Collect 2 testimonials or case studies.
- [ ] Write the unit-economics sheet.

**Acceptance:** 3 paying customers, 2 testimonials, unit economics written down.

### Week 4 (Days 25–31): Retention and packaging

- [ ] Measure week-1 return rate.
- [ ] Interview 3 churned or inactive users.
- [ ] Fix the biggest drop-off.
- [ ] Test one packaging change (annual discount, Pro positioning, or a
      high-volume tier) — one change, not three.
- [ ] Publish the data-driven content piece.
- [ ] Add a simple referral or shareable report loop.

**Acceptance:** 25% week-1 retention, 5 paying customers, 2 case studies.

### Week 5 (Days 32–38): Investor assets

- [ ] Write the one-page memo.
- [ ] Build the 10-slide deck.
- [ ] Build the target list with warm paths.
- [ ] Prepare the data room: entity, cap table, IP assignment, financial model,
      metrics, legal docs, security review. The index and weekly collection
      routine are already drafted in `INVESTOR-EVIDENCE-PACK.md`.
- [ ] Draft three outreach templates: warm intro request, direct angel, fund.
- [ ] Rehearse the 60-second and 5-minute pitch.

**Acceptance:** memo, deck, list, data room, and a rehearsed pitch.

### Week 6 (Days 39–45): Outreach and decisions

- [ ] Send 5 personalized warm requests per day.
- [ ] Take 20–30 conversations.
- [ ] Track every touch; follow up three times.
- [ ] Ask for the next step explicitly: intro, second meeting, or term sheet.
- [ ] Decide on the GTM hire.
- [ ] Decide whether to run a formal raise or extend the launch phase.

**Acceptance:** 20 conversations, 5 serious, 1 lead or a clear “not yet” signal.

---

## 5. Decision gates

| Day | Gate | If pass | If fail |
| --- | --- | --- | --- |
| 3 | ICP, wedge, and blocker list written | Start Week 1 | Do not start production work until the ICP is chosen |
| 10 | A stranger can complete the full flow | Start soft launch | Delay outreach; fix the flow |
| 24 | 20 activated, 3 paying | Continue to retention | Diagnose the funnel; do not hire |
| 45 | 5 paying, 25% week-1 retention, 2 testimonials | Start the raise | Extend 30 days; do not run a formal raise |
| 60 | 20 investor conversations, 5 serious | Run the process | Bootstrap, consulting, or revisit the wedge |

The gates are deliberately conservative. A premature raise costs more than a
delayed one.

---

## 6. Contributor plan

| When | Who | Count | Why |
| --- | --- | --- | --- |
| Days 1–30 | Nobody full-time | 0 | Distribution is the bottleneck; more engineers slow you down |
| Days 1–30 | Specialist contractor, only if needed | 0–1 | Security review, infra, or one integration that costs you more than a week |
| Days 31–45 | GTM/growth candidates | Identify 2–3 | Highest-leverage hire if revenue exists |
| Day 45+ | GTM/growth | 1 | Only if paying users and a repeatable funnel |
| After revenue | Designer or full-stack generalist | 1 | Keep shipping while you sell |
| Only if needed | Technical cofounder | 1 | Complementary capability + commitment + vesting |

**Do not** add open-source contributors to the core repository. It contains
pricing, billing, guardrails, and user-data paths. If you want a community,
split a narrow, non-core piece into its own repo.

---

## 7. Risks

| Risk | Likelihood | Mitigation |
| --- | --- | --- |
| Email lands in spam | Medium | SPF/DKIM/DMARC, warm-up, test with real inboxes |
| Stripe live verification delays | Medium | Start the business verification now; keep manual invoicing as a fallback |
| Legal/counsel delays | Medium | Start Week 0; launch with clear drafts and a stated review date |
| Auto-apply violates platform terms | High | Counsel review; keep the human in the loop; limit automation; document the guardrails |
| AI/infra costs erase margin | Medium | Cap usage per plan; measure cost per evaluation; price above cost |
| Solo-founder bandwidth | High | Protect deep-work blocks; say no to features; use the gates |
| Consent default limits measurement | Medium | Use aggregate server-side counts; do not weaken consent for analytics |
| Internal README or plan leaks | Low | Keep the repo private; move this file out before publishing |

---

## 8. Immediate next 72 hours

1. [ ] Confirm the four assumptions in section 0.
2. [ ] Write the ICP and wedge sentences.
3. [ ] Run the README “Before you ship” checklist and create the blocker list.
4. [ ] Create the domain, mail, hosting, Postgres, and Stripe accounts.
5. [ ] Book 5 user calls for Week 2.
6. [ ] Start the entity/counsel conversation.
7. [ ] Create the metrics sheet.
8. [ ] Draft the one-page memo skeleton (even with placeholders).

---

## 9. Inputs needed to finalize dates

- Current runway and monthly burn.
- Hours per week you can commit.
- Whether anything is deployed today, and where.
- Any users, waitlist, revenue, or design partners that already exist.
- Target raise amount and use of funds.
- Whether you are solo and whether you want a cofounder.

---

## 10. Weekly operating cadence

- **Monday:** review the one metric and the guardrail; pick the three
  priorities for the week.
- **Wednesday:** user calls; no internal meetings.
- **Friday:** ship, write a short update (what moved, what did not, next week),
  and update the investor list if you are in outreach.
- **Daily during outreach:** 30 minutes of personalized messages before email
  triage.
