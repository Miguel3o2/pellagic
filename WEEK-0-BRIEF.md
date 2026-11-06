# Pelagic — Week 0 Launch Brief

**Status:** Engineering hardening is committed and pushed (`a7ba752`, docs
`7963e8b`). Week 0 starts when the founder confirms the inputs in section 8.  
**Owner:** Umar  
**Goal:** A dated, owned Week 0 that closes the external launch blockers and
books the first five user calls — without adding features.

> Internal document. Do not publish.

---

## 1. The beachhead (draft — confirm)

**ICP, one sentence:** Mid-level software engineers applying to 20+ roles a
month who are getting few or no interviews and cannot tell which requirements
their resume fails to prove.

**Wedge, one sentence:** Pelagic reads a resume against one real posting and
shows, with evidence, which requirements it proves, which it does not, and what
to change before applying — deterministically, without inventing skills.

**Why this segment first:**

- High application volume means repeated use, not a one-off check.
- They can judge the report against the posting, so feedback is fast and honest.
- They gather in named communities (alumni groups, Slack/Discord, subreddits,
  bootcamp cohorts), so the first 20 users are reachable without paid ads.
- A better interview rate is worth $19–$79/month; a generic resume writer is not.

**Not the ICP:** senior executives, career changers with no target role, and
anyone looking for a mass auto-applier with no review step. Those users need a
different product and a different sales motion.

**Positioning line:** “See what your resume proves — and what it does not —
before you apply.”

---

## 2. Launch offer (matches the product today)

| Tier | Price | What they get | Why it exists |
| --- | --- | --- | --- |
| Free | $0 | Evaluation workspace, five-axis evidence scores, ATS checks, gap list, resume versions, sourcing, tracker | One honest evaluation, no card |
| Starter | $19/mo, or $15/mo billed annually ($180/yr) | Everything in Free, 200 applications/month through the extension, automation queue, application profile, follow-up limits | An active search |
| Pro | $79/mo, or $63/mo billed annually ($756/yr) | Everything in Starter, 600 applications/month, best-fit-first queue, one attempt per role, durable usage ledger | A search at full volume |

**Founding-member option (decision, not a commitment):** 20% off the annual
price for the first 10 paying users, with a stated end date. Use it only if it
shortens the path to the first five payments; do not discount below the point
where support and AI costs erase the margin.

**Guardrails stay the same at every tier:** missing skills are reported as gaps,
never inserted; the automation ceiling is 22 sends/day by default; the extension
executes, the server does not submit forms.

---

## 3. Week 0 blocker list (external)

The code-side audit is in `PRODUCTION-READINESS.md`. These are the items that
need accounts, credentials, money, or counsel.

| # | Blocker | Owner | Target date | Evidence of done |
| --- | --- | --- | --- | --- |
| 1 | Domain + DNS | You | TBD | `APP_FRONTEND_URL` resolves over HTTPS |
| 2 | Host (single container) | You | TBD | Image runs and `/api/health` is reachable |
| 3 | Managed PostgreSQL | You | TBD | App boots with `SPRING_DATASOURCE_URL` pointing at it |
| 4 | Mail provider + SPF/DKIM/DMARC | You | TBD | Verification, reset, and deletion emails arrive in Gmail and Outlook |
| 5 | Private `JWT_SECRET` | You | TBD | Preflight passes; the image refuses the placeholder |
| 6 | Stripe live keys, four price IDs, webhook secret | You | TBD | One real low-value purchase and one cancellation |
| 7 | Entity/counsel + ten legal placeholders | You + counsel | TBD | Preflight prints `PASS` with real legal text |
| 8 | Backups + one restore drill | You | TBD | Restore timed; last known-good snapshot identified |
| 9 | Uptime + error alerts | You | TBD | A test alert reaches you |
| 10 | Analytics (optional) | You | TBD | `VITE_POSTHOG_KEY` passed as a build arg |
| 11 | Full smoke test | You | TBD | `PRODUCTION-READINESS.md` section 5 is complete |

**Rule:** no new product features during Week 0. The only code changes allowed
are fixes for a blocker found by the smoke test.

---

## 4. Metrics sheet

Track one primary number per week and one guardrail. Everything else is context.

| Week | Primary metric | Target | Guardrail | Source |
| --- | --- | --- | --- | --- |
| 0 | Production blockers closed | 100% | No new features | This brief |
| 1 | A stranger completes the full flow | 1 | No broken signup | Smoke test |
| 2 | Activated users | 20 | Activation rate ≥ 40% | Product DB / analytics |
| 3 | Paying customers | 3 | Refund rate = 0 | Stripe |
| 4 | Week-1 return rate | ≥ 25% | 5 paying customers | Product DB |
| 5 | Investor assets ready | Memo + deck + list | No outreach before this | Data room |
| 6 | Warm investor conversations | 20 | 5 serious, 1 lead | Outreach sheet |

**Definitions:**

- **Activated:** signed up, verified, and completed at least one evaluation
  against their own resume and a real posting.
- **Paying:** a real charge captured. A trial, a promise, or a manually granted
  plan does not count.
- **Week-1 return:** at least one evaluation in days 7–14 after activation.

---

## 5. First five user calls

Ask five people in the ICP, not friends who will be polite. Book 20 minutes.

**Script (do not pitch in the first 10 minutes):**

1. “Walk me through your last three applications. What did you do before you
   hit submit?”
2. “Which part of the search feels most out of control?”
3. “When a role rejects you, what do you change before the next one?”
4. “Have you paid for anything in this search? What was it, and did it help?”
5. “If a report showed which requirements your resume actually proves, what
   would you need to see to trust it?”
6. “Can I follow up in two weeks with an early version and watch you use it?”

**Record:** exact quotes, the last three roles, the tools they already pay for,
and the moment they hesitate. Do not record resume text or other personal data
without consent.

**Output:** the five most repeated phrases become the landing-page copy; the
three biggest hesitations become the activation fixes.

---

## 6. Design partner offer

Offer 5–10 design partners:

- Free Pro for 60 days.
- In exchange: a 20-minute call now, a 20-minute call after two weeks,
  permission to quote them anonymously, and a testimonial if it works.
- White-glove onboarding: you sit with them for the first evaluation.
- No obligation to pay. At the end, ask for a paid conversion if they got value.

Do not call this a “beta” in public. It is a small number of guided onboardings,
not an indefinite free tier.

---

## 7. Outreach templates

Keep every message short and specific. No deck on the first touch.

**Warm intro request**

> Hi [name] — I’m building Pelagic, a tool that shows which requirements a
> resume actually proves for a specific job. I’m looking for five [role] in
> [city/community] to try it before launch. Is there one person you’d introduce
> me to? I’ll send a two-line note they can ignore.

**Direct message to a community member**

> I saw your post about [specific problem]. I’m building a report that shows
> which requirements your resume proves and which it doesn’t, against one real
> posting. Would you try it on your last application and tell me where it is
> wrong? No pitch, no card.

**Design partner invite**

> I’m onboarding five people personally before launch. You’d get Pro free for
> 60 days. I’d ask for one 20-minute call now, one after two weeks, and a blunt
> review of the report. Interested?

**Follow-up**

> Following up once: the offer is still open, and I’d value the blunt feedback
> even if the answer is no.

---

## 8. Decisions needed from the founder

These change the dates and the order. Defaults are in parentheses.

| Decision | Why it matters | Options / default |
| --- | --- | --- |
| Hours per week | The plan assumes full-time; below ~25 hours/week, double the calendar | Full-time / 25–40 / 10–25 |
| Runway and monthly burn | Sets the raise deadline and the maximum time before revenue | Months of runway |
| Current deployment status | Changes Week 0 from “deploy” to “verify” | Nothing / local / staging / live |
| Existing users, waitlist, revenue, design partners | Changes Week 2 from “launch” to “convert” | Counts and names |
| Target raise | Sizes the investor list and the memo | Pre-seed amount and use of funds |
| Entity status | Blocks the legal pages and Stripe verification | Not formed / in progress / formed |
| Domain, host, mail provider, Stripe status | Picks the Week 0 account sequence | Any preference |
| Legal details | The ten placeholders in `Terms.tsx` and `Privacy.tsx` | Entity name, registered address, privacy/legal contacts, postal address, EU/UK representative, currency, liability floor, jurisdiction, venue — or a counsel timeline |
| Founding-member pricing | Changes the first-revenue experiment | Yes / no / decide after 10 calls |

If the legal details are not ready, launch can still proceed only after counsel
reviews the drafts and the placeholders are replaced. The preflight will refuse
the current text.

---

## 9. Guardrails

- **No cold investor outreach** until the Day 45 gate. Warm, advisor, and
  design-partner conversations are allowed now.
- **No engineering hires before Day 30.** At most one contractor, only for a
  specific launch blocker that costs more than a week.
- **One GTM hire at Day 45**, only with paying users and a repeatable funnel.
- **No open-source contributors on the core repository.**
- **Scoring stays deterministic and explainable.** Never invent skills.
  `SUGGESTED` has zero score effect; `VERIFIED` does not add to the live score.
- **Do not weaken the consent default** to get analytics numbers.
- **Keep the repository private.** `README.md`, this brief, the launch plan, and
  the production audit are internal.

---

## 10. 72-hour checklist

- [ ] Confirm the decisions in section 8.
- [ ] Write the final ICP and wedge sentences.
- [ ] Create the domain, mail, hosting, managed Postgres, and Stripe accounts.
- [ ] Start the entity/counsel conversation.
- [ ] Book five user calls for Week 2.
- [ ] Create the metrics sheet.
- [ ] Draft the one-page investor memo skeleton (placeholders are fine).
- [ ] Fill `.env.production` from the template and run the preflight. Expect
      the legal placeholders to block it until counsel is done.
- [ ] Deploy to the chosen host once the accounts exist.
- [ ] Run the smoke test in `PRODUCTION-READINESS.md` section 5.

**Week 0 is done when:** the blocker table has an owner and a date for every
row, the five calls are booked, and the deploy path has been walked once on the
real host.
