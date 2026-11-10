# Pelagic — investor evidence pack

> **Internal. Do not send before the Day 45 gate.** This is the index and the
> collection routine, not the pitch. The one-page narrative is
> `INVESTOR-MEMO.md`; the plan and calendar are `LAUNCH-PLAN.md`. Cold investor
> outreach stays off until the gate is met. Warm advisor, operator, and
> design-partner conversations are allowed before then.

**Gate date:** 2026-12-21 (Day 45)  
**Fallback review:** 2027-01-05 (Day 60)  
**Owner:** Umar

---

## 1. The gate (hard)

Every row needs a measured value, a date, and a source. “Not measured yet” is an
acceptable entry; an estimate is not.

| # | Evidence | Target | Source of truth | Current | Date |
| --- | --- | --- | --- | --- | --- |
| 1 | Live product on a real domain | HTTPS, signup, email, health check | Production URL + `/api/health` | Not live | |
| 2 | Activated users | 20–50 | Database query in section 3 | Not measured | |
| 3 | Paying customers or signed pilots | 3–5 | Stripe charges or signed pilot letters | 0 | |
| 4 | Week-1 return | ≥ 25% | Evaluation timestamps | Not measured | |
| 5 | Testimonials or case studies | 2 | Signed permission + quote | 0 | |
| 6 | Unit economics | Cost per evaluation, cost per AI edit, margin at $19 and $79 | Stripe + model usage + infra bill | Not measured | |
| 7 | Entity, IP, cap table | Signed and current | Counsel + cap-table export | Not started | |
| 8 | Deck and target list | 10 slides, 30–40 names with warm paths | Deck file + tracker | Draft memo only | |

**Rule:** do not cold-mail an investor while any of rows 1–5 is unmet. A warm
conversation may happen earlier, but it is a learning conversation, not a raise.

---

## 2. The weekly evidence routine

Every Friday, 30 minutes. Do not skip a week because the numbers are small.

1. Export the raw data: Stripe charges, evaluation timestamps, signups, and
   composer usage.
2. Update the weekly metrics table in `WEEK-0-TRACKER.md`.
3. Save one artifact per metric: a CSV, a screenshot, or a dated query result.
4. Write one sentence on what changed and why.
5. Mark any metric that is not measured. Do not fill the gap with a guess.
6. Pick the single weakest metric and the one action that would move it next
   week.

At Day 45 the pack is an assembly job, not a research project.

---

## 3. Metric definitions and sources

| Metric | Definition | Source | Owner |
| --- | --- | --- | --- |
| Verified signup | Email verified, terms accepted | `users` table | You |
| Activated user | Verified signup with at least one evaluation against their own resume and a real posting | `evaluation` + `tracked_job` rows | You |
| Activation rate | Activated users ÷ verified signups in the cohort | Query above | You |
| Time to first value | Median hours from verified signup to first completed evaluation | Timestamps | You |
| Paying customer | A captured Stripe charge, not a trial or a promise | Stripe export | You |
| Signed pilot | A written pilot agreement with a start date and a success metric | Signed PDF | You |
| Week-1 return | Activated users with at least one evaluation in days 7–14 after activation | Evaluation timestamps | You |
| Week-4 return | Same, days 28–35 | Evaluation timestamps | You |
| AI cost per application | Composer token cost ÷ prepared applications in the period | `ai_composition_usage` + provider bill | You |
| Support load | Support tickets per 10 activated users per week | Inbox tag | You |
| Paid churn | Cancellations ÷ paid customers at the start of the month | Stripe export | You |
| Gross margin | Revenue − (infra + model + payment fees) ÷ revenue | Stripe + bills | You |

**Consistency rule:** use the same definition every week. If a definition
changes, write the date and restate the prior weeks.

---

## 4. Artifact checklist

### Product evidence

- [ ] Live URL, HTTPS, `/api/health` response, and a demo account with no real
      personal data.
- [ ] Three anonymized evaluations: the posting, the score, the evidence lines,
      and the gaps.
- [ ] One application packet review screenshot showing the resume diff, answer
      evidence, flags, and the approval gate.
- [ ] One audit-page screenshot showing a packet hash, a composition event, an
      answer confirmation, and a submission outcome.
- [ ] One AI cost ledger screenshot showing all-time/month spend, known tokens,
      unknown attempts, and a fallback row with its reason.
- [ ] One screenshot of the extension stopping on a required legal checkbox
      without clicking it.
- [ ] Test evidence: 427 backend tests, 21 extension tests, 38 tool tests, and a
      green CI link. Re-run on the release commit, not an old one.
- [ ] The composer fallback: a rejected draft keeps the original resume and no
      answers.

### Customer evidence

- [ ] Two testimonials with written permission and the person’s role.
- [ ] Three case studies: the role, the gap the product found, the change the
      person made, and the outcome. If there is no outcome yet, say so.
- [ ] Design-partner table with status, first evaluation date, and week-2 call.
- [ ] Five user-call notes with exact quotes, not paraphrases.
- [ ] A list of the last three applications for each design partner, with the
      time each one took.

### Financial evidence

- [ ] Stripe export: charges, refunds, disputes, MRR, and the first paying date.
- [ ] Infrastructure bill: host, database, mail, monitoring.
- [ ] Model bill reconciled against `GET /api/applications/costs`; if the
      composer is disabled, write "not enabled" rather than zero. Unknown
      attempts are shown separately, not treated as free.
- [ ] Gross margin at $19 and $79, with the assumptions written down.
- [ ] Monthly burn and runway in months.
- [ ] CAC and payback only if a channel has produced a paying customer; otherwise
      “not measured.”

### Legal and company evidence

- [ ] Entity formation, EIN, operating agreement, and cap table.
- [ ] IP assignment from every founder and contractor.
- [ ] Terms, Privacy, DPA, and cookies with real legal details and no
      placeholders.
- [ ] Counsel sign-off on AI disclosures, sensitive-question handling, legal
      attestations, and automated submission.
- [ ] A data-retention and deletion policy that matches the code.
- [ ] Insurance, if a customer or platform requires it.

### GTM evidence

- [ ] ICP and wedge one-pagers.
- [ ] Channel tests: what was tried, spend, signups, activation, and paying.
- [ ] Twenty warm conversations logged with the next step.
- [ ] A 30–40 name investor list with a warm path and one specific reason for
      each.
- [ ] The founding-member offer and the price test.

---

## 5. Data-room index

Use view-only links. Watermark PDFs. Do not put resume text, passwords, API keys,
or customer personal data in the room.

```text
01-company/        entity, EIN, operating agreement, cap table, IP assignment
02-product/        live URL, demo account, screenshots, architecture, test report
03-traction/       weekly metrics, activation cohort, retention, case studies
04-financials/     Stripe export, bills, margin model, burn, runway
05-legal/          Terms, Privacy, DPA, counsel memo, retention policy
06-team/           founder bio, advisor agreements, hiring plan
07-gtm/            ICP, wedge, channel tests, call notes, warm-intro list
08-deck/           the 10-slide deck and the one-page memo
```

**Access rule:** send the memo first, then a view-only folder after a real
conversation. Do not send the full room cold. Keep a list of who has access and
revoke it when the process ends.

---

## 6. Evidence quality rules

- **Measured, dated, sourced.** One number, one source. Link the export or the
  query, not a screenshot of a screenshot.
- **“Not measured yet” is allowed.** An estimate presented as a measurement is
  not.
- **No resume text or personal data without written consent.** Anonymize
  examples and keep the permission on file.
- **No secrets.** Redact API keys, tokens, connection strings, and customer
  emails.
- **Reproducible.** If you cannot re-run the query or re-open the export, it is
  not evidence.
- **Separate fact from plan.** Label projections, assumptions, and targets.
- **Do not round up.** A 24.6% return is 24.6%, not 25%.

---

## 7. Day 45 review agenda (90 minutes)

1. **Scorecard (15 min):** pass/fail every row in section 1. No discussion of
   the story before the numbers.
2. **User behavior (20 min):** what activated users actually did, the exact
   quotes, and the strongest retention signal.
3. **Unit economics and runway (15 min):** cost per evaluation, cost per AI edit,
   margin, burn, and months left.
4. **Evidence quality (10 min):** the three strongest artifacts and the three
   weakest. Fix the weakest before sending anything.
5. **Decision (20 min):** raise now, extend to Day 60 with one specific fix,
   narrow the wedge, or stop. Write the decision and the date.
6. **If raise (10 min):** the 20 warm paths, who sends the memo, the ask, and the
   first five meetings.

**Decision rule:** raise only if rows 1–5 pass. If one row fails, extend only
with a leading indicator that is already moving. Do not raise on a story.

---

## 8. If the gate is missed

- Do not cold-mail investors to compensate for weak traction.
- Extend to Day 60 only with a written hypothesis, the metric that will prove it,
  and a weekly checkpoint.
- Narrow to the segment with the best week-1 return, even if it is smaller than
  the original ICP.
- If there is no retention after 60 days, stop and reassess the product. A raise
  will not fix a product people do not return to.

---

## 9. What is already ready

- The deterministic evaluation, evidence, and gap report.
- The AI application composer with an all-or-nothing evidence guard.
- The review gate with per-item confirmation for sensitive and legal answers.
- The extension that never clicks a legal checkbox and stops on a required one.
- The test suite and the production preflight.
- The one-page memo draft and the 45-day plan.

## 10. What is still missing

- A live domain, host, managed PostgreSQL, mail with SPF/DKIM/DMARC, a private
  JWT secret, live Stripe keys and webhook, backups, and monitoring.
- Real legal details, entity/counsel sign-off, and a cap table.
- Activated users, paying customers, retention data, and testimonials.
- A deck and a 30–40 name warm-path investor list.

The first group is parked until paid accounts and counsel are available. The
second group needs other people. The engineering work that does not need either
is done; the weekly routine in section 2 is what turns it into evidence.
