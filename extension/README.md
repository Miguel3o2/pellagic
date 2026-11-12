# Pelagic job panel, runner and capture

A Manifest V3 extension for Chrome and Edge. It does three jobs:

- **Job panel** appears on the posting you click. It shows the title, company,
  location, source and easy-apply label, and saves the role to your tracker with
  one press. On a single posting it shows a small **Pelagic** launcher; the full
  panel opens from that launcher, from a job-card click, or from the toolbar.
- **Capture this job** reads the posting you are already viewing and saves it to
  your Pelagic tracker, with its source, posted date, and easy-apply label.
- **Application runner** claims one prepared application from your Pelagic
  account, fills the employer's real form in your own signed-in browser, and
  reports what happened.

It is not a bot farm or a scraper. The panel reads a posting only after you click
a job card or press **Show job panel**, and it sends nothing until you press
**Save to tracker**. The server schedules and authorises application work; this
extension is the only thing that touches an employer's page, and it stops rather
than guesses whenever the form asks something your profile does not answer.

## What it will not do

- It does not crawl, scrape, or open job boards in the background. The panel
  reads the active tab once, after you click a job card, the launcher, or the
  toolbar action.
- It does not automate an easy apply on LinkedIn, Indeed, Glassdoor, or
  JobStreet. Those roles are labelled and filtered; you apply on the original
  site.
- It does not store a job-board password. It uses the sign-in you already have
  on the Pelagic site.
- It does not solve or bypass a CAPTCHA. A challenge ends the attempt and brings
  the tab forward.
- It does not guess an answer. A required field it cannot classify, a blank
  answer, a required demographic question, a required consent checkbox, or a
  multi-step form all end the attempt as `blocked`.
- It does not send anything on its own until you have a plan, **automation on**,
  and a complete set of application answers.

Blocked and failed attempts cost no quota. Only a submission the form confirms
is reported as `submitted`.

## Install (unpacked, while there is no store listing)

1. Open `chrome://extensions` (or `edge://extensions`).
2. Turn on **Developer mode**.
3. Choose **Load unpacked** and select this `extension/` folder.
4. Pin **Pelagic** to the toolbar.

Chrome will warn that the extension can read and change data on websites. That
is what filling an employer's form requires; see **Permissions** below for the
exact scope.

## Connect

1. Start the API and the site (`tools/start-backend.ps1`, `npm run dev`).
2. Sign in at <http://localhost:5173>.
3. Open **Account → Application answers** and fill every field. The runner will
   not start while the panel says something is still needed.
4. Open the extension and press **Connect**. It reads the site's existing
   `token` from the tab you are signed in on; there is no second password.
5. The operator gives the account a plan and turns automation on (the SQL is in
   the root `README.md`). The popup shows the plan, the allowance and the
   standing instruction.

The **Connection** panel changes the API address (default
`http://localhost:8080`) and the site address (default
`http://localhost:5173`). Both are stored in `chrome.storage.local`.

## Use the job panel

1. Open LinkedIn, Indeed, Glassdoor, JobStreet, or a company career site.
2. Click a job card. The Pelagic panel appears in the bottom-right corner with
   the title, company, location, source and easy-apply label.
3. Press **Save to tracker**. The role uses the same tracker import path as the
   toolbar capture, so the 500-role cap, URL deduplication, and existing
   `APPLIED`/`INTERVIEWING` statuses are preserved.
4. Press **Open tracker** to see the role in Pelagic.

On a single posting the extension first shows a small **Pelagic** launcher
instead of covering the page. Click the launcher to open the panel. If you are
on a site that is not in the built-in list, open the extension and press
**Show job panel on this page**, or right-click the page and choose
**Show Pelagic job panel**. The same button is the escape hatch for a job board
that changes its markup.

The panel reads the visible page only after you click a card, the launcher, or
the toolbar action. It does not walk the site, open links, or collect postings in
the background. **Save to tracker** is the only action that sends the draft to
Pelagic.

## Capture a job

1. Open the posting on LinkedIn, Indeed, Glassdoor, JobStreet, or the employer's
   site.
2. Open the extension and press **Capture this job**.
3. The extension reads the page's schema.org `JobPosting` data when it exists,
   then falls back to the visible heading and meta description. It sends one
   draft to `POST /api/tracker/import` with the site's source label, the posted
   date, and whether a visible control says **Easy Apply**.
4. The role appears in your tracker. The popup offers **Open tracker**.

The importer reads one page at a time and never follows a link. A page without a
title or company is refused rather than saved as an empty row.

## What a run does

The service worker ticks once a minute when the browser is open:

1. Read the subscription. If automation is off, stop.
2. Read the application answers. If incomplete, stop and say which answers are
   missing.
3. `POST /api/automation/tasks/claim`. A `204` means there is nothing to do.
4. Open the job link in an inactive tab.
5. Generate the résumé PDF from the **frozen packet's** text, so the file is the
   document that was approved, not a later edit.
6. Inject `filler.js` and fill only fields whose labels it recognises.
7. Check that every visible required field has a value. If one does not, report
   `blocked` with its label and focus the tab.
8. Click the submit control and look for a **new** confirmation: success text
   that was not on the page before the click, or a new confirmation URL. A
   "thank you" line already in the posting, or an "applied" in the application
   page's own URL, is not evidence. A confirmed submission reports `submitted`
   and closes the tab. Anything else reports `blocked` (needs a person) or
   `failed` (no confirmation and no way to tell).

The popup's **Run one now** button performs the same pass immediately.

## What it fills

From **Account → Application answers**: first and last name, email, phone,
location, LinkedIn, GitHub, website, work authorization, sponsorship, salary
expectation, notice period, and "how did you hear about us". From the frozen
packet: the cover letter and the résumé PDF.

A field that is already filled is left alone, so browser autofill or a manual
edit is not overwritten.

It picks one form on the page — the one with a résumé upload, or one with at
least two identity fields and an application-shaped submit — and stays inside
it. A header search box or a footer newsletter signup is left alone, including
its required fields.

## Permissions

- `storage` — the session token, the last result, the blocked-tab reference, and
  the two addresses.
- `tabs`, `scripting` — open the employer's page, inject the filler, inject the
  panel on demand, and read the active tab when you press **Capture this job**
  or **Show job panel**.
- `alarms` — the one-minute tick.
- `contextMenus` — the right-click **Show Pelagic job panel** action for a site
  outside the built-in list.
- Host permissions: `http://localhost:8080/*` and `http://localhost:5173/*` for
  the local product, plus `http://*/*` and `https://*/*` because an employer's
  form can be on any origin and a captured posting can be on any job board.
- The declared content scripts run only on the named job boards and common ATS
  hosts. Every other origin is untouched until you press **Show job panel** or
  use the context menu.

There is no remote code, no analytics, and no third-party script. The only
network calls are to the configured API.

A store build should narrow the broad host permissions to an allowlist or
request optional per-origin grants. This unpacked build keeps them broad so a
tracked role on an unfamiliar ATS can be attempted without editing the manifest.

## Privacy

The Pelagic token lives in `chrome.storage.session`, which is memory-only and is
cleared when the browser closes; it is not exposed to content scripts. The last
result and the blocked-tab reference live there too. The two addresses live in
`chrome.storage.local`.

The extension does not read or store the employer's page beyond what it needs to
fill fields. The job panel and **Capture this job** are the only times it reads a
posting: the draft you asked for is sent to the Pelagic API only when you press
**Save to tracker** or **Capture this job**. It does not send anything else
except the claim, the report, and the PDF request. A submitted tab is closed. A
blocked tab is left open and focused so you can finish it; press **Done** in the
popup to release the pause. If you close it instead, the next tick notices that
the form is gone and resumes on its own.

The popup footer links to the configured site's Privacy Policy, Terms of Service
and Data Processing Addendum. Those pages are drafts until the operator supplies
the legal entity and contact details and counsel reviews them.

## Limits worth knowing

- One page only. A form behind a second **Continue** step reports "more than one
  step" rather than clicking through a flow it cannot verify.
- Visible CAPTCHA widgets and challenge iframes stop the run. Invisible
  reCAPTCHA/Turnstile may still be present without a visible widget; if the
  employer rejects the submission, the run reports `blocked` or `failed`.
- Consent checkboxes are never ticked on your behalf.
- Demographic questions (gender, race, veteran status, disability) are not
  stored, so a required one blocks.
- The tab opens in the background. A site that refuses to render while hidden
  can produce an empty form; the run then reports `blocked`.
- A form that renders after the page loads is given six seconds to appear. A
  page with no application form at all blocks after that.
- Only the top-level frame is filled. A form embedded in an iframe on a wrapper
  page reports `blocked` rather than being reached into.
- The server queues a role once. A blocked form is not retried automatically;
  the next sweep moves on.

## Testing

Pure matching and capture parsing, without a browser:

```
npm run test:extension
```

The capture tests cover host-to-source mapping, easy-apply detection, HTML
cleanup, JSON-LD `JobPosting` mapping, and date normalisation. The panel tests
cover job-detail URL recognition for each named board and common ATS, card-click
detection, draft cleaning, and the title/company guard that prevents a blank or
site-name card.

A real DOM, without an employer:

```
node tools/mock-ats-server.cjs
```

Then open <http://localhost:5199/>:

- `/form?harness=1` — a clean form plus a **Run the filler** button. It should
  fill every field, attach a one-line fake PDF, submit, and show a confirmation.
  A footer signup on the same page must be left untouched.
- `/form?harness=1&captcha=1` — blocks on the CAPTCHA.
- `/form?harness=1&unknown=1` — blocks on the unanswered required question.
- `/form?harness=1&consent=1` — blocks on the consent checkbox.
- `/form?harness=1&multistep=1` — blocks on the Continue-only step.
- `/search` — a job search box. It must not be mistaken for an application form;
  both search fields stay empty.

The harness serves the current `filler.js` from disk, so there is no copy to keep
in sync.

## Files

| File | Purpose |
| --- | --- |
| `manifest.json` | MV3 manifest, permissions, content scripts, service worker, popup |
| `background.js` | tick, claim, tab, PDF, inject, confirm, report, capture, panel messages |
| `capture.js` | read one active posting; no network access |
| `panel-core.js` | pure URL, card-click, and draft rules for the panel |
| `job-panel.js` | shadow-DOM launcher and panel; reads only after a click |
| `filler.js` | field classification and filling; no network access |
| `popup.html/.css/.js` | connection, capture, panel launcher, plan, run, blocked form |
| `test/filler.test.mjs` | pure matching tests (`node --test`) |
| `test/capture.test.mjs` | pure capture parsing tests (`node --test`) |
| `test/panel-core.test.mjs` | pure panel URL and draft tests (`node --test`) |

`filler.js` is injected into the extension's isolated world. It can read and
write the page's DOM but is invisible to the page's own scripts.
