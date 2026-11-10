# Week 0 tracker

> Internal. Copy these tables into a spreadsheet if that is easier to update.
> Do not put resume text, passwords, or other sensitive personal data here.

**Week 0:** 2026-11-06 to 2026-11-09  
**Day 3 gate:** 2026-11-09  
**Owner:** Umar

**Status 2026-11-09:** the engineering items are complete. The external items
(paid accounts, counsel, user calls, deploy) are parked, not forgotten; see the
note under the blocker table.

---

## 1. Weekly metrics

| Week | Dates | Activated | Paying | Week-1 return | Notes |
| --- | --- | --- | --- | --- | --- |
| 0 | 11-06 to 11-09 | — | — | — | Blockers closed |
| 1 | 11-10 to 11-16 | — | — | — | First stranger completes the flow |
| 2 | 11-17 to 11-23 | — | — | — | 20 activated |
| 3 | 11-24 to 11-30 | — | — | — | 3 paying |
| 4 | 12-01 to 12-07 | — | — | — | 25% week-1 return, 5 paying |
| 5 | 12-08 to 12-14 | — | — | — | Memo, deck, list |
| 6 | 12-15 to 12-21 | — | — | — | 20 warm conversations |

**Definitions:** activated = signed up, verified, and completed at least one
evaluation against their own resume and a real posting. Paying = a real charge
captured. Week-1 return = at least one evaluation in days 7–14 after activation.

---

## 2. User calls

Target: five calls booked for 2026-11-17 to 2026-11-23.

| Name | ICP fit | Last 3 applications | Biggest pain | Tools paid for | Willingness to pay | Design partner? | Follow-up | Notes |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
|  |  |  |  |  |  |  |  |  |
|  |  |  |  |  |  |  |  |  |
|  |  |  |  |  |  |  |  |  |
|  |  |  |  |  |  |  |  |  |
|  |  |  |  |  |  |  |  |  |

**Rule:** do not pitch in the first 10 minutes. Record exact quotes, not
paraphrases. Do not record resume text without consent.

---

## 3. Design partners

Target: 5–10 partners, free Pro for 60 days, two calls, a testimonial if it
works.

| Name | Status | Onboarded | First evaluation | Week-2 call | Testimonial | Paid? | Notes |
| --- | --- | --- | --- | --- | --- | --- | --- |
|  |  |  |  |  |  |  |  |
|  |  |  |  |  |  |  |  |
|  |  |  |  |  |  |  |  |
|  |  |  |  |  |  |  |  |
|  |  |  |  |  |  |  |  |

**Status values:** invited / booked / onboarded / active / lapsed / converted.

---

## 4. Investor pipeline (do not contact before Day 45)

Target: 30–40 names, 15–20 angels/operators, 10–15 pre-seed funds, 3–5
accelerators only if the terms and timing fit.

| Name | Firm | Warm path | Thesis fit | Last touch | Next step | Date | Notes |
| --- | --- | --- | --- | --- | --- | --- | --- |
|  |  |  |  |  |  |  |  |
|  |  |  |  |  |  |  |  |
|  |  |  |  |  |  |  |  |
|  |  |  |  |  |  |  |  |
|  |  |  |  |  |  |  |  |

**Rule:** warm intro first; cold only when there is no path. Personalize every
message with one specific reason. Ask for a conversation, not money, in the first
message. Follow up three times, then stop.

---

## 5. Blockers

| # | Blocker | Owner | Target | Status | Evidence |
| --- | --- | --- | --- | --- | --- |
| 1 | Domain + DNS | You | 11-07 | Open |  |
| 2 | Host | You | 11-07 | Open |  |
| 3 | Managed PostgreSQL | You | 11-08 | Open |  |
| 4 | Mail + SPF/DKIM/DMARC | You | 11-08; verify 11-10 | Open |  |
| 5 | Private JWT secret | You | 11-08 | Open |  |
| 6 | Stripe live keys + prices + webhook | You | 11-13 | Open |  |
| 7 | Entity/counsel + legal placeholders | You + counsel | start 11-06; drafts 11-16 | Open |  |
| 8 | Backups + restore drill | You | 11-14 | Open |  |
| 9 | Uptime + error alerts | You | 11-14 | Open |  |
| 10 | Analytics (optional) | You | 11-14 | Open |  |
| 11 | Full smoke test | You | 11-16 | Open |  |

**Status values:** Open / In progress / Blocked / Done.

**Current constraint (2026-11-09):** every open item needs a paid account,
counsel, or another person. They are intentionally parked until those are
available. The engineering work that does not need them is complete: the
composer, review gate, extension answer filling, and their tests shipped in
`9f87bc9`; the read-only audit page shipped on Day 4.

---

## 6. Day 3 gate (2026-11-09)

- [x] ICP and wedge written. See `WEEK-0-BRIEF.md`.
- [x] Every blocker has an owner and a date. See the table above.
- [ ] Domain, host, Postgres, mail, and Stripe accounts created (or the
      verification step started). **Parked:** requires paid accounts.
- [ ] Entity/counsel conversation started. **Parked:** requires counsel/paid
      time. The counsel brief and questions are ready in
      `LEGAL-COUNSEL-BRIEF.md`.
- [ ] Five user calls requested or booked. **Parked:** requires other people.
- [x] Metrics sheet created. This tracker is the sheet until it is copied into a
      spreadsheet.
- [ ] Deploy path walked once on the real host, or the first deploy attempted.
      **Parked:** no host or paid account yet. `DEPLOY-RENDER.md` has the
      runbook ready.

**Engineering completed on Day 3:** the AI application composer, the per-item
confirmation gate, the review drawer, and the extension answer filling are
implemented and tested. See the `2026-11-09` entry in `LAUNCH-PLAN.md` and
`AUTONOMOUS-APPLICATIONS.md`.

**Engineering completed on Day 4:** the read-only audit page at
`/dashboard/audit` shows packet hashes, composition events, confirmations and
submission outcomes. It uses the existing application endpoints and adds no
mutation path; the review gate stays on `/dashboard/automation`.
