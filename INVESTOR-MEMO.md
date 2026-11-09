# Pelagic — Pre-seed memo (draft)

> **Draft. Do not send.** Replace every `[bracket]`. Send only after the Day 45
> gate in `LAUNCH-PLAN.md`: 20–50 activated users, 3–5 paying customers or
> signed pilots, a week-1 return rate of at least 25%, and two testimonials.
> This is the one-page memo; the deck is separate.

**One line:** Pelagic shows a job seeker which requirements their resume actually
proves for a specific role — and which gaps to close before applying.

---

## 1. The problem

[Target user] applies to [N] roles a month. Each application takes [time], and
most rejections arrive without a reason. They cannot tell whether the resume
failed on a missing skill, a weak evidence line, an ATS parse problem, or
something else, so they keep sending the same resume and get the same result.

Existing tools make the problem worse in different ways: resume writers invent
experience, keyword scanners optimize for the parser rather than the reader, and
auto-appliers increase volume without improving fit. None of them show the
evidence behind a score.

## 2. The wedge

Pelagic reads a resume against one real posting and shows, with evidence, which
requirements the resume proves, which it does not, and what to change before
applying. The score is deterministic and explainable. Missing skills are reported
as gaps, never inserted. The user stays in the loop.

**Why now:** [one specific change in the market, the tooling, or the hiring
process that makes this possible now — not a generic “AI is changing everything”].

## 3. What we built

- An evaluation workspace with five axis scores and the evidence behind each one.
- ATS parse checks, a gap list, and resume versions.
- Sourcing from public job boards and a tracker with the report attached.
- A deterministic resume editor that does not invent skills.
- An optional AI editor that marks additions in brackets and discards unmarked
  rewrites.
- A browser extension and an automation queue with a human review step.
- Stripe billing at $19 (Starter) and $79 (Pro), with a free tier.

**Demo:** [link] · **Repo:** private · **Docs:** [link]

## 4. Early signal

Fill this only with measured numbers. If a number is not measured, write “not
measured yet”; do not estimate.

- Activated users: [ ]
- Paying customers: [ ]
- Week-1 return rate: [ ]
- Design partners: [ ]
- Testimonials or case studies: [ ]
- Revenue / ARR: [ ]

## 5. Business model and unit economics

| Item | Value |
| --- | --- |
| Free | $0 |
| Starter | $19/mo, or $15/mo billed annually |
| Pro | $79/mo, or $63/mo billed annually |
| Cost per evaluation | [ ] |
| Cost per AI edit | [ ] |
| Gross margin at $19 | [ ] |
| Gross margin at $79 | [ ] |
| CAC | [ ] |
| Payback period | [ ] |

## 6. Competition

| Category | Examples | What they do | What they miss |
| --- | --- | --- | --- |
| Resume writers | [ ] | Generate prose | Invent experience; no evidence |
| Keyword scanners | [ ] | Match terms | Optimize for the parser, not the reader |
| Auto-appliers | [ ] | Increase volume | No fit signal; platform risk |
| Recruiter tools | [ ] | Screen candidates | Not built for the candidate’s decision |

**Our difference:** evidence-first, deterministic, human-in-the-loop, and
explicit about gaps. The same guardrails at every price.

## 7. Team

[Founder name] — [role], [relevant background], [why this problem is personal].
[Any advisor or contractor, with role and commitment.]

**Hiring plan:** one GTM/growth hire after paying users and a repeatable funnel.
No engineering hires before Day 30. No open-source contributors on the core repo.

## 8. The ask

Raising **[$ amount] pre-seed** for **[use of funds]** to reach **[milestones]**
in **[months]**.

- Use of funds: [engineering / GTM / legal / infrastructure / runway].
- Milestones: [live product, N paying users, retention, first GTM hire].
- Instrument: [SAFE / priced round], [valuation or cap], [minimum cheque].

## 9. Risks and mitigations

| Risk | Mitigation |
| --- | --- |
| Auto-apply violates platform terms | Human review, conservative limits, counsel review |
| AI cost erases margin | Usage caps, deterministic fallback, price above cost |
| Distribution is the bottleneck | One beachhead, design partners, founder-led sales |
| Legal/entity delays | Started in Week 0; counsel reviews the drafts |
| Solo-founder bandwidth | Gates, no new features during launch, one GTM hire after revenue |

## 10. What must be true before this is sent

- [ ] A live product on a real domain, with a working signup and email.
- [ ] 20–50 activated users.
- [ ] 3–5 paying customers or signed pilots.
- [ ] Week-1 return rate of at least 25%.
- [ ] Two testimonials or case studies.
- [ ] Unit economics written down.
- [ ] Entity, IP assignment, and cap table in order.
- [ ] A 10-slide deck and a 30–40 name target list with warm paths.

**Contact:** [name] · [email] · [calendar link]

> The collection plan, metric definitions, artifact checklist, and data-room
> index are in `INVESTOR-EVIDENCE-PACK.md`. Use it to fill sections 4 and 5; do
> not estimate a number that the pack does not measure.
