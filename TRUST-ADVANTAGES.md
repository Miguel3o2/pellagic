# Trust advantages — the wedge against Jobright-style auto-apply

> Internal positioning note. It describes what the product actually does and
> where the proof lives. It is not a competitor fact sheet: Jobright's public
> reception is polarized, and several critical write-ups come from competitors
> or affiliates. Compete on our mechanics, not on unverifiable claims about
> theirs.

## The one-sentence position

**Pelagic prepares a truthful application, shows its evidence, and waits for
you. It does not sell volume, invent experience, or make you email support to
stop paying.**

That is the advantage. Every claim below maps to code, a test, or a visible
screen.

## The four weaknesses and our answer

| Weakness in the auto-apply category | What Pelagic does instead | Where it lives | Proof |
| --- | --- | --- | --- |
| The "agent" promise outruns the product; mass applications can look like anomalies to ATSs | Prepare + review is the launch stance. A packet is frozen and waits in `PENDING_APPROVAL`; the browser cannot claim it until a person releases it. There is a 22/day ceiling, one attempt per role, and no auto-submit on third-party boards | `SubscriptionService`, `AutomationService`, `V19__review_gate_default.sql`, `AUTOMATION_ALLOW_UNATTENDED=false` | `AutomationTest.theReviewGateHoldsAPacketUntilItIsApproved`, `theReviewGateCannotBeTurnedOffDuringLaunch`; packet drawer |
| AI resume hallucinations: false skills or metrics | The model proposes; a deterministic validator checks every edit against the user's own resume/profile. A draft with any violation is discarded whole. Every accepted change carries before/after text and named evidence. A skill the user lacks stays a gap | `ApplicationComposer`, `EvidenceValidator`, `PacketChange`, `DashboardAutomation` trust summary | Composer/validator tests; packet drawer shows evidence coverage, refused drafts, and per-item confirmations |
| Billing friction: continued charges, buried cancel, opaque pricing | Public monthly/annual prices. In-app **Cancel at period end** schedules the cancellation with Stripe, stops the next charge, and keeps the paid allowance usable until the period ends. A charge after cancellation is treated as a refund bug. Price changes need notice before they apply to a renewal | `Pricing.tsx`, `Billing.tsx`, `POST /api/billing/cancel`, `V20__billing_cancellation.sql` | `BillingControllerTest`, `StripeWebhookTest.aCancellationAtPeriodEndIsVisibleBeforeTheSubscriptionEnds`; visible cancellation state on Billing & plan |
| US-centric coverage | The feed carries UK, EU, India, Gulf and remote roles. Job search has region examples for London, Berlin, Bengaluru and Dubai, and matches the employer's own location text. Adzuna, Jooble and Careerjet are the keyed paths to broader country coverage | `Jobs.tsx`, sourcing adapters, `SOURCING_*` configuration | Live refresh counts; keyed adapters are fixture-tested until real keys exist |

## The visible product proof

A customer should be able to see the advantage without reading this document:

1. **Pricing page:** public prices, an explicit billing promise, and a
   cancel-from-the-product statement.
2. **Billing & plan:** the review gate is shown as required during launch, not
   as a switch that quietly turns human review off; a cancellation shows the
   date access ends and states there is no next charge.
3. **Packet drawer:** a trust summary at the top says how many resume edits name
   their evidence, whether an AI draft was refused, and how many sensitive or
   legal answers still need confirmation.
4. **Job search:** region examples outside the US, plus an honest note that
   salaries, currency and sponsorship are shown as the employer wrote them.

## What we must not claim

- Do not say "no hallucinations". Say: **the model cannot add an unmarked fact,
  and a draft that fails the evidence check is discarded whole.**
- Do not say "one-click cancellation" before live Stripe is configured. Say:
  **in-app cancel at period end when billing is connected.**
- Do not claim LinkedIn, Indeed, Glassdoor or JobStreet coverage from scraping.
  Those rows come from a user export, capture, or a licensed feed; there is no
  scraper.
- Do not claim visa sponsorship, salary conversion, or country coverage the
  feed does not actually contain. A missing detail is shown as missing.
- Do not promise an unattended "apply while you sleep" mode. The launch stance
  is prepare + review.

## Metrics that make the wedge real

Track these before and after launch:

- review approval rate and edit rate per packet;
- percentage of packets with a refused AI draft;
- percentage of resume changes with named evidence (target: 100%);
- sensitive/legal items confirmed per packet;
- cancellation completion rate and any charge-after-cancel reports;
- share of searches and saves outside the US;
- support requests containing "cancel", "refund" or "charged".

If cancellation complaints stay at zero while paid activation grows, the
billing promise is working. If evidence coverage drops below 100%, stop shipping
AI composition until it is restored.
