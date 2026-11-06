# Pelagic — counsel brief (draft)

> **Internal working document, not legal advice.** This is the packet to send to
> a lawyer so the first conversation is about decisions, not discovery. Replace
> every `[bracket]` before sending. Do not publish this file.

**Prepared:** 2026-11-06  
**Operator:** [Company legal name]  
**Product:** Pelagic, a resume-to-job evidence and application workspace  
**Domain:** [domain]  
**Contact:** [name], [email], [phone]

---

## 1. What Pelagic does

Pelagic helps an individual job seeker evaluate a resume against one real job
posting. It returns five deterministic axis scores with the evidence behind each
one, an ATS parse check, a gap list, and suggested edits. Missing skills are
reported as gaps; they are never inserted into the resume.

The product also includes:

- resume versions and a deterministic editor;
- an optional AI editor that may only add bracketed text;
- public job sourcing and a tracker;
- an application profile and a browser extension that fills one employer form at
  a time, with a human review step;
- an optional consented resume corpus used to measure keyword effectiveness;
- Stripe subscriptions at Free, Starter ($19/month or $15/month annual) and Pro
  ($79/month or $63/month annual).

**What it is not:** it is not an employer or recruiter tool, it does not make
hiring decisions, it does not guarantee interviews, and it does not bypass
CAPTCHAs or multi-step forms.

**Next product route:** an AI application composer that tailors the resume and
drafts answers to the form’s questions during an application session. The design
is in `AUTONOMOUS-APPLICATIONS.md`. It is evidence-bound by default: the model may
not invent employers, titles, dates, degrees, metrics or skills. It may draft
sensitive or legal answers only from explicit user input or saved preferences,
and every sensitive/legal item requires explicit per-item confirmation; it never
silently checks a legal attestation. The launch mode is prepare + review, not
unattended submission. Counsel should review this route before it is enabled for
users.

---

## 2. Entity and operator facts to confirm

| Item | Answer |
| --- | --- |
| Legal entity name | [Company legal name] |
| Entity type and jurisdiction | [e.g. limited company, LLC] |
| Registration number | [ ] |
| Registered address | [registered address] |
| Trading/postal address | [postal address] |
| Founder(s) and ownership | [ ] |
| IP assignment from founders/contractors | [ ] |
| VAT/GST/sales-tax registrations | [ ] |
| EU/UK representative required? | [ ] |
| Insurance (E&O, cyber) | [ ] |
| Trademark status for “Pelagic” | [ ] |

**Why this matters:** the name, address, currency, liability floor, governing
law and venue in the public Terms must match the entity that contracts with
users and with Stripe. A mismatch creates avoidable consumer and payment risk.

---

## 3. Data inventory

The table describes what the shipped code stores or sends. It is the basis for
the Privacy Policy and the DPA. Counsel should confirm the retention periods and
the lawful basis for each row.

| Category | Examples | Source | Purpose | Where it lives | Current retention |
| --- | --- | --- | --- | --- | --- |
| Account | Email, name, password hash, sign-in provider, verification state, terms version and acceptance time, last login | User | Create, secure and support the account | PostgreSQL | Until account deletion |
| Security and audit | User id, sign-in success/failure, client IP, password-change and email-change events, rate-limit counters | User and server | Security, abuse prevention, dispute evidence | Application logs and PostgreSQL | Host log retention; audit lines as long as needed for security |
| Resume | Resume name, text, content hash, versions | User | Evaluate, edit and reuse the resume | PostgreSQL | Newest 20 versions; until deletion |
| Evaluation and report | Resume text, job description, axis scores, evidence, gaps, suggestions, confidence, verdict, report JSON | User | Explain the score and keep a record | PostgreSQL | Until the tracker entry or account is deleted |
| Tracker | Job title, company, location, URL, source, status, notes, events | User | Track applications and outcomes | PostgreSQL | Until deletion |
| Sourcing | Public postings, match scores, saved/skipped decisions | Public job boards; user decisions | Suggest roles and remember decisions | PostgreSQL | Until deletion; public postings may persist |
| Application profile | First/last name, phone, location, LinkedIn, GitHub, website, work authorization, sponsorship, salary expectation, notice period, referral source | User | Fill application forms | PostgreSQL | Until deletion |
| Automation | Tasks, runs, generated packet JSON, status, errors, timestamps, extension outcomes | User and extension | Prepare and execute one application at a time | PostgreSQL | Until deletion; usage records kept for quota, audit and disputes |
| Billing | Stripe customer and subscription ids, plan, status, period, webhook events | Stripe and user | Provide paid plans, invoices and support | PostgreSQL and Stripe | As long as tax and accounting law requires |
| Consented corpus | Encrypted resume text, de-identified keyword observations, feedback, one-way account hash | User opt-in | Measure keyword effectiveness | Persistent volume | 365 days by default; deleted on account deletion; per-account quota |
| Analytics | Anonymous browser id, page views, sign-up/evaluation/edit events, page path/URL/referrer, technical info | User opt-in | Activation funnel and product improvement | PostHog Cloud | Provider retention setting |
| Email | Address, verification and reset codes, message content and delivery metadata | User and server | Verify, reset, notify and delete | Mail provider | Provider retention; codes are short-lived |
| AI editor | Resume text, job description, candidate skills | User action | Suggest bracketed additions | OpenAI or the configured OpenAI-compatible provider | Per provider terms; confirm no-training and retention |
| AI application composer | Tailored resume text, draft answers, evidence map, flags, model and prompt metadata | User action | Prepare a specific application | PostgreSQL packet JSON and the AI provider | Packet until deletion; provider per its terms |
| Browser extension | Session token, API base, site URL, task status, blocked reason | User and extension | Claim and run one task | Browser local/session storage | Cleared on sign-out or uninstall |
| Support | Messages, logs, screenshots the user chooses to send | User | Answer requests and debug | Email and host logs | As long as needed for support |

**Sensitive data:** the product is not designed for special-category data. Users
could paste health, disability, ethnicity or other sensitive details into a
resume or application answer. The Terms and DPA should tell users not to submit
special-category data unless the parties have agreed safeguards in writing.

---

## 4. Data flows

### 4.1 Sign-up and sign-in

1. The user submits an email and password, or signs in with a supported provider.
2. The backend stores a BCrypt hash (cost 12), never the password.
3. A verification code is sent through the configured mail provider.
4. The user accepts the Terms; the version and timestamp are stored.
5. The backend issues a JWT signed with a private secret. Sessions can be retired
   by changing a generation value on the account.

### 4.2 Evaluation

1. The user submits a resume and a job description.
2. The deterministic scorer runs in the backend and returns evidence, gaps and
   suggestions. It does not call an AI model.
3. If the user saves the result, the report is stored with the tracker entry.
4. If the user opts in, the resume and de-identified observations are written to
   the encrypted corpus.

### 4.3 AI editor

Only when the user presses an AI action, the backend sends the resume text, the
job description and the candidate skills to the configured provider. The prompt
requires the model to reproduce the original and bracket every addition. The
automatic editor runs locally and sends nothing.

### 4.4 Sourcing

The backend reads public postings from Ashby, Greenhouse and Lever boards and
from employer career pages. The user's resume is scored against those postings
server-side. The user's IP and identity are not sent to the job boards.

### 4.5 Tracker and automation

The user saves a role, creates a task, and the browser extension claims it. The
extension fetches the application profile, fills one employer form in the user's
own browser, and reports submitted, blocked or failed. The employer site receives
whatever the user submits. The backend stores the packet and the outcome.

### 4.6 Billing

The browser asks the backend for a Stripe Checkout or Portal URL. Stripe collects
payment details; Pelagic receives customer, subscription and status identifiers,
not card numbers. The webhook is authenticated by the Stripe signature over the
raw body.

### 4.7 Analytics

Analytics is off until the visitor allows it. The browser id is random, not the
account id. Events carry product facts, page path/URL and referrer. Resume text,
job descriptions and email addresses are not sent.

### 4.8 AI application composition

When the user requests an application, the composer may send the resume, the job
description, the application profile fields needed for the form, and the form’s
free-text questions to the AI provider. It returns a tailored resume, draft
answers, an evidence map and flags. The packet is frozen and hashed; the user
reviews it unless the auto-submit policy passes. Sensitive and legal questions
may be sent for a draft only when the user has supplied the fact or preference;
the response is flagged and must be confirmed item by item. Legal attestation
boxes are never auto-checked. The audit record stores the model, prompt version,
evidence, confirmations and user edits.

### 4.9 Export and deletion

The account page can download a JSON export of the account, resumes, tracker,
sourcing decisions, application profile, automation tasks, runs and subscription.
Deletion requires the typed email and, for password accounts, the password. It
deletes the user row, cascades the owned rows and removes corpus files by the
one-way subject hash. An audit line records the deletion. Backups may persist for
a limited period.

---

## 5. Third parties and subprocessors

| Provider | Role | Data | Notes |
| --- | --- | --- | --- |
| [Hosting provider] | Hosting | All data in transit and at rest | Need DPA, region, backup terms |
| [Managed PostgreSQL] | Database | All structured data | Need DPA, encryption, backup retention |
| SendGrid / Postmark / SMTP | Email delivery | Email address, codes, message content | Need DPA and data-retention terms |
| Stripe | Payments | Billing details, customer/subscription ids | Stripe is a controller for some data; use its DPA |
| OpenAI or compatible provider | AI editor, only on user action | Resume text, job description, skills | Need no-training, retention and DPA terms |
| PostHog Cloud | Product analytics, opt-in | Anonymous id, events, page path/URL | Need DPA and retention setting |
| Ashby, Greenhouse, Lever | Public job feeds | Public postings | No user personal data sent |
| Cloudflare / DNS | Domain and CDN | IP and request metadata | Need DPA if in the path |
| Better Stack / error monitoring | Uptime and errors | IP, request metadata, stack traces | Need DPA if enabled |
| Counsel, accountant, contractors | Professional services | Limited business data | Need confidentiality and data-protection terms |

**Action:** publish a current subprocessor list and give B2B customers notice of
material changes. Confirm whether each provider offers an EU/UK data-processing
addendum and standard contractual clauses.

---

## 6. Security measures in the shipped code

- TLS for browser and database connections; HSTS at the host.
- BCrypt cost 12 for passwords; constant-time comparison for sign-in and reset.
- Private JWT secret; token generation; session retirement on password/email
  change.
- Rate limits on authentication, evaluation and other expensive routes.
- Account-enumeration-resistant responses for sign-in, verification and reset.
- Stripe webhook signature verification over the raw body.
- AES-256-GCM encryption for the consented corpus; one-way account hash.
- No card numbers stored; Stripe hosts payment fields.
- Production guard refuses H2, the committed JWT placeholder, console mail,
  localhost origins and a half-configured Stripe set.
- Account export and deletion in the product.
- Backups and restore runbook in `PRODUCTION-READINESS.md`.

**Gaps to confirm:** log retention, backup encryption, access reviews, incident
response, vulnerability disclosure, penetration testing, and whether the host
provides a SOC 2 report or equivalent.

---

## 7. The ten placeholders in the public pages

The preflight refuses to pass until all ten are replaced. They appear in
`src/pages/Terms.tsx` and `src/pages/Privacy.tsx`.

| Placeholder | Where | What it needs | Question for counsel |
| --- | --- | --- | --- |
| `[Company legal name]` | Terms §1; Privacy §1 | Exact registered entity name, including suffix | Which entity contracts with users and Stripe? |
| `[registered address]` | Privacy §1 | Registered office address | Can we use the registered office, or must we use a trading address? |
| `[postal address]` | Terms §16; Privacy §12 | Address for legal notices and privacy requests | Is a mail-forwarding address acceptable? |
| `[privacy contact email]` | Privacy §§1, 5, 8, 12 | Monitored privacy mailbox | Who handles data-subject requests and within what SLA? |
| `[legal contact email]` | Terms §§15, 16 | Monitored legal-notice mailbox | Can this be the same mailbox as privacy? |
| `[representative name and address]` | Privacy §12 | EU/UK representative, or a clear statement that none is required | Are we required to appoint one under GDPR Art. 27 / UK GDPR? |
| `[currency]` | Terms §10 | Currency for prices and refunds | Must match Stripe; do we need local-currency pricing? |
| `[liability floor]` | Terms §14 | Minimum liability cap | What floor is enforceable for consumers and B2B? |
| `[jurisdiction]` | Terms §15 | Governing law | Which law applies to consumers and to B2B customers? |
| `[venue]` | Terms §15 | Exclusive courts | Which courts, and what mandatory consumer rights override this? |

**Do not guess these.** A wrong jurisdiction or liability floor is worse than a
delayed launch. If counsel cannot finish before the Day 10 gate, keep the site
private and move the gate; do not publish placeholder legal text.

---

## 8. Open questions for counsel

### Entity and contracts

1. Which entity should contract with users, Stripe and the mail provider?
2. Do we need founder IP assignments, contractor agreements and a cap table now?
3. Is “Pelagic” available as a trademark in our markets and classes?

### Consumer terms

4. Are the Free, Starter and Pro plans B2C, B2B, or both? The Terms should say.
5. What refund, cancellation and cooling-off position is required, especially
   for EU/UK consumers and digital services?
6. Is the liability cap and floor enforceable, and which liabilities cannot be
   excluded?
7. How should we handle material changes to the Terms and version acceptance?

### Data protection

8. Are we a controller, a processor, or both for each data category?
9. What is the lawful basis for the optional corpus, and how do we prove consent
   and withdrawal?
10. What retention periods should we publish for logs, backups, billing records
    and support messages?
11. Do we need an EU/UK representative, and what exactly should the Privacy
    Policy say?
12. Which international-transfer mechanism applies to each subprocessor?
13. What is the incident-response and breach-notification timeline?
14. Do we need a DPIA for the corpus, analytics, or automated application
    filling?

### AI and automation

15. What disclosures are required for the AI editor and the automatic editor?
16. Does filling and submitting employer forms raise contract, computer-misuse,
    or platform-terms issues? The product already stops on CAPTCHAs and
    multi-step forms; is that enough?
17. What do the AI provider’s terms say about training, retention and
    subprocessors, and do we need a separate DPA?
18. If the AI drafts resume edits and free-text answers, who is responsible for
    their accuracy, and what disclaimer or review requirement is needed?
19. We plan to let the AI draft EEO, disability, veteran, criminal-history and
    salary-history answers only from explicit user input or saved preferences,
    with per-item confirmation. Is that sufficient, and what should the default
    be when the user has no preference?
20. We plan to let the AI explain a legal attestation but never check the box; the
    user must confirm each one. Is that sufficient, and what record should we
    keep of the confirmation?
21. Is unattended submission to an employer/ATS permitted by the site’s terms,
    and what allowlist, rate limit, disclosure and kill switch should we use?
22. Do we need to label AI-generated content in the UI or in the submitted
    application?
23. What audit records should we keep for a disputed application, and for how
    long?
24. Does the AI composer change the controller/processor analysis or the DPIA?
25. Are there jurisdictions where automated application submission or AI-drafted
    answers are restricted or require disclosure?

### Marketing, accessibility and tax

18. If we add email marketing, what consent and unsubscribe rules apply?
19. Does the European Accessibility Act or ADA/WCAG apply to a B2C SaaS launch?
20. What VAT/GST/sales-tax registrations and Stripe Tax settings do we need?

---

## 9. What to send counsel

- This brief.
- `AUTONOMOUS-APPLICATIONS.md` if the AI application route is in scope.
- `src/pages/Terms.tsx`, `src/pages/Privacy.tsx`, `src/pages/DPA.tsx`.
- The data inventory and subprocessor table above.
- The Stripe, mail, hosting, AI and analytics provider terms or DPAs.
- The account export and deletion code paths (or a demo).
- The production deploy runbook and security notes in `PRODUCTION-READINESS.md`.
- Any entity, cap-table and IP-assignment documents.

**Ask for:** a redline of the Terms and Privacy Policy, a DPA review, a
subprocessor list, a retention schedule, and a short memo on the open questions.
Set a deadline that fits the Day 10 gate; if the review cannot finish, move the
gate rather than publishing placeholders.

---

## 10. Definition of done

- [ ] Entity, address, contacts and representative are confirmed.
- [ ] Currency matches Stripe and the pricing page.
- [ ] Liability floor, governing law and venue are approved.
- [ ] Terms and Privacy are redlined and the draft banner is removed.
- [ ] DPA and subprocessor list are ready for B2B customers.
- [ ] Retention schedule matches the code and the backups.
- [ ] AI, automation and analytics disclosures are approved.
- [ ] If the AI application composer is enabled: evidence-bound editing, sensitive
      question confirmation, legal-attestation handling, auto-submit policy, AI
      disclosure and audit retention are approved.
- [ ] Refund/cancellation and tax positions are written down.
- [ ] `npm run check:production-env -- .env.production` prints `PASS`.
