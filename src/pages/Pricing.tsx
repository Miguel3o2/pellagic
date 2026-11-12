import { useEffect, useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { getConfig, getSubscription, startCheckout, type Subscription } from '../lib/api'
import { track } from '../lib/analytics'

type Period = 'monthly' | 'annual'
type PaidPlan = 'STARTER' | 'PRO'

interface Plan {
  id: 'free' | 'starter' | 'pro'
  name: string
  tagline: string
  monthly: number
  annual: number
  ctaLabel: string
  to?: string
  checkoutPlan?: PaidPlan
  featured?: boolean
  features: string[]
}

const PLANS: Plan[] = [
  {
    id: 'free',
    name: 'Free',
    tagline: 'For one honest evaluation at a time',
    monthly: 0,
    annual: 0,
    ctaLabel: 'Open the workspace',
    to: '/evaluate',
    features: [
      'Evaluation workspace, samples and your own posting',
      'Five axis scores with the evidence behind them',
      'ATS parse checks, gap list and resume versions',
      'Job search and tracker on your account',
      'No application allowance',
    ],
  },
  {
    id: 'starter',
    name: 'Starter',
    tagline: 'For an active search',
    monthly: 19,
    annual: 15,
    ctaLabel: 'Start checkout',
    checkoutPlan: 'STARTER',
    featured: true,
    features: [
      'Everything in Free',
      '200 applications a month through the extension',
      'Automation queue under your standing instruction',
      'Application profile and follow-up limits',
      'The same guardrails at every tier',
    ],
  },
  {
    id: 'pro',
    name: 'Pro',
    tagline: 'For a search at full volume',
    monthly: 79,
    annual: 63,
    ctaLabel: 'Start checkout',
    checkoutPlan: 'PRO',
    features: [
      'Everything in Starter',
      '600 applications a month',
      'Best-fit-first queue across sourced roles',
      'One attempt per role, with a durable usage ledger',
      'The same guardrails at every tier',
    ],
  },
]

interface FeatureGroup {
  name: string
  rows: { label: string; values: [string, string, string] }[]
}

const COMPARISON: FeatureGroup[] = [
  {
    name: 'Evaluation',
    rows: [
      { label: 'Evaluations', values: ['Included', 'Included', 'Included'] },
      { label: 'Paste your own posting', values: ['Included', 'Included', 'Included'] },
      { label: 'Job search across public boards', values: ['Included', 'Included', 'Included'] },
      {
        label: 'Search UK, EU, India, Gulf and US roles',
        values: ['Included', 'Included', 'Included'],
      },
      { label: 'Tracker with the report attached', values: ['Included', 'Included', 'Included'] },
      { label: 'Score history', values: ['Included', 'Included', 'Included'] },
    ],
  },
  {
    name: 'Documents',
    rows: [
      { label: 'Resume files (PDF, DOCX, Markdown)', values: ['Included', 'Included', 'Included'] },
      { label: 'Resume versions on your account', values: ['20 versions', '20 versions', '20 versions'] },
      { label: 'ATS parse report', values: ['Included', 'Included', 'Included'] },
      { label: 'Deterministic resume editor', values: ['Included', 'Included', 'Included'] },
      { label: 'AI editor with bracketed additions', values: ['When configured', 'When configured', 'When configured'] },
    ],
  },
  {
    name: 'Applications',
    rows: [
      { label: 'Applications per month', values: ['0', '200', '600'] },
      { label: 'Browser extension executor', values: ['—', 'Included', 'Included'] },
      { label: 'Automation queue with pause', values: ['—', 'Included', 'Included'] },
      { label: 'Daily automation ceiling', values: ['—', '22 / day', '22 / day'] },
      { label: 'Usage ledger and quota', values: ['—', 'Included', 'Included'] },
      { label: 'Follow-up limits', values: ['—', '7 / 14 / 21 days', '7 / 14 / 21 days'] },
    ],
  },
  {
    name: 'Guardrails',
    rows: [
      { label: 'Missing skills', values: ['Reported as gaps', 'Reported as gaps', 'Reported as gaps'] },
      { label: 'Invented experience', values: ['Never', 'Never', 'Never'] },
      { label: 'Scoring weights', values: ['Published', 'Published', 'Published'] },
    ],
  },
]

const FAQ = [
  {
    question: 'How is the score calculated?',
    answer:
      'Five weighted axes — skills, experience, stack, seniority and domain — blended into one number. The weights are published and the arithmetic is shown on the method page with a worked example, so you can recompute the overall figure from the parts.',
  },
  {
    question: 'Will the editor write experience I do not have?',
    answer:
      'No. The deterministic editor re-orders your own bullets, writes a term you already used in its canonical form, and removes ATS hazards. The optional AI editor may add a skill only inside square brackets; if it writes an unmarked word the draft is discarded and the deterministic version is used. A skill that is not in your text stays a gap.',
  },
  {
    question: 'Is my resume stored on your servers?',
    answer:
      'Yes, when you save it to your account. It is a version log: the newest row is current, duplicate text is not saved again, and the newest twenty versions are kept. The account resume is what job search and automation use; a report is stored only when you save the role to the tracker. The evaluation workspace also keeps a draft in this browser tab. The optional training corpus is separate, encrypted, and only written when you opt in on that submission.',
  },
  {
    question: 'Why does Pro say 600 applications and not 1,000?',
    answer:
      'The automation engine spreads a plan across the calendar with a default ceiling of 22 applications a day. 22 a day over the shortest month is 616, so the full 600-application allowance is deliverable even in February. Advertising 1,000 would be a promise the daily limit cannot keep.',
  },
  {
    question: 'How does billing work?',
    answer:
      'Paid plans use Stripe Checkout when the server has a Stripe secret key, webhook secret and all four monthly/annual price IDs configured. If this page says billing is not connected, no payment provider is configured and an operator grants the plan manually. We do not show a card form that cannot complete, and Stripe handles the card details when checkout is live.',
  },
  {
    question: 'Can I cancel without contacting support?',
    answer:
      'Yes. Billing & plan has a Cancel at period end button. It schedules the cancellation with Stripe, stops the next charge, and keeps the plan and remaining allowance usable until the end of the period you already paid for. You do not need to email anyone or hunt through the Stripe portal, though the portal still works if you prefer it.',
  },
  {
    question: 'Will the price change without notice?',
    answer:
      'The price shown here is the price Stripe charges. If we change a price, existing subscribers get notice before the change applies to a renewal; we do not rely on a silent increase at checkout. Annual plans are charged once for the year shown, not monthly.',
  },
  {
    question: 'Do you only work for US job searches?',
    answer:
      'No. The feed reads public employer boards and public feeds that carry UK, EU, India, Gulf and remote roles, and the search box matches the location text the employer supplied. Job search has quick city examples for London, Berlin, Bengaluru and Dubai. We do not convert salaries or promise visa sponsorship: those stay exactly as the employer wrote them, and a missing detail is shown as missing rather than guessed.',
  },
  {
    question: 'What actually runs today?',
    answer:
      'Parsing, scoring, job search, the tracker, resume versions, the application profile and the automation queue run against the backend. The extension is the executor; the server does not submit forms. The AI editor is enabled only when a model key is configured. Billing is enabled only when Stripe is configured.',
  },
]

export default function Pricing() {
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const [period, setPeriod] = useState<Period>('monthly')
  const [billingEnabled, setBillingEnabled] = useState(false)
  const [currentPlan, setCurrentPlan] = useState<Subscription['plan'] | null>(null)
  const [checkoutBusy, setCheckoutBusy] = useState<PaidPlan | null>(null)
  const [note, setNote] = useState<{ tone: 'ok' | 'error' | 'info'; text: string } | null>(null)
  const signedIn = Boolean(localStorage.getItem('token'))

  useEffect(() => {
    let active = true
    void getConfig().then((config) => {
      if (active) setBillingEnabled(config.billing.enabled)
    })
    if (signedIn) {
      void getSubscription()
        .then((subscription) => {
          if (active) setCurrentPlan(subscription.plan)
        })
        .catch(() => undefined)
    }
    return () => {
      active = false
    }
  }, [signedIn])

  useEffect(() => {
    const status = searchParams.get('checkout')
    if (status === 'success') {
      setNote({
        tone: 'ok',
        text: 'Checkout complete. Your plan updates when Stripe confirms the payment; refresh this page or open Billing & plan in a moment.',
      })
    } else if (status === 'cancelled') {
      setNote({ tone: 'info', text: 'Checkout cancelled. Nothing was charged.' })
    }
  }, [searchParams])

  async function checkout(plan: PaidPlan) {
    if (!signedIn) {
      navigate('/login')
      return
    }
    setCheckoutBusy(plan)
    setNote(null)
    try {
      const result = await startCheckout(plan, period)
      track('checkout_started', { plan, period })
      window.location.href = result.url
    } catch (error) {
      setNote({
        tone: 'error',
        text: error instanceof Error ? error.message : 'Could not start checkout',
      })
      setCheckoutBusy(null)
    }
  }

  return (
    <div className="page">
      <div className="page-head">
        <p className="eyebrow">Pricing</p>
        <h1>Pay for the search, not for a horoscope.</h1>
        <p className="lede">
          Scoring, job search and a versioned resume are included. The paid tiers add an application
          allowance and the automation queue. Paid plans use Stripe Checkout when the server is
          configured; if billing is not connected, this page says so and no card is requested.
        </p>
      </div>

      <div className="billing">
        <div className="segmented" role="group" aria-label="Billing period">
          <button
            type="button"
            className={`seg ${period === 'monthly' ? 'on' : ''}`}
            aria-pressed={period === 'monthly'}
            onClick={() => setPeriod('monthly')}
          >
            Monthly
          </button>
          <button
            type="button"
            className={`seg ${period === 'annual' ? 'on' : ''}`}
            aria-pressed={period === 'annual'}
            onClick={() => setPeriod('annual')}
          >
            Annual
          </button>
        </div>
        <p className="meta">Annual billing is about 20% cheaper than paying monthly.</p>
      </div>

      {note && (
        <p className={`status ${note.tone}`} role="status">
          <span>{note.text}</span>
        </p>
      )}

      <div className="grid-3">
        {PLANS.map((plan) => {
          const price = period === 'annual' ? plan.annual : plan.monthly
          return (
            <article className={`price ${plan.featured ? 'featured' : ''}`} key={plan.id}>
              <div className="price-head">
                <p className="meta">{plan.name}</p>
                {plan.featured && <span className="tag strong-tag">Most popular</span>}
              </div>
              <div className="amt">{price === 0 ? 'Free' : <>${price} <small>/ month</small></>}</div>
              <p className="meta price-billing">
                {price === 0
                  ? 'No card, and nothing to cancel'
                  : period === 'annual'
                    ? billingEnabled
                      ? `$${price * 12} billed once a year`
                      : `would be $${price * 12} once a year`
                    : billingEnabled
                      ? 'billed monthly through Stripe'
                      : 'not chargeable today'}
              </p>
              <p className="meta">{plan.tagline}</p>

              <ul>
                {plan.features.map((feature) => (
                  <li key={feature}>{feature}</li>
                ))}
              </ul>

              {plan.to ? (
                <Link className="btn ghost wide" to={plan.to}>
                  {plan.ctaLabel}
                </Link>
              ) : signedIn && currentPlan && currentPlan !== 'FREE' ? (
                <Link className="btn ghost wide" to="/billing">
                  Manage billing
                </Link>
              ) : billingEnabled ? (
                signedIn ? (
                  <button
                    className="btn ghost wide"
                    type="button"
                    disabled={checkoutBusy !== null}
                    onClick={() => {
                      if (plan.checkoutPlan) void checkout(plan.checkoutPlan)
                    }}
                  >
                    {checkoutBusy === plan.checkoutPlan ? 'Opening Stripe…' : plan.ctaLabel}
                  </button>
                ) : (
                  <Link className="btn ghost wide" to="/login">
                    Sign in to subscribe
                  </Link>
                )
              ) : (
                <button className="btn ghost wide" type="button" disabled>
                  Billing not connected
                </button>
              )}
            </article>
          )
        })}
      </div>

      <p className="meta" style={{ marginTop: '1.4rem' }}>
        Every tier reports missing skills as gaps. None of them insert experience you did not write.
        Automation is capped at 22 sends a day by default, so Pro's 600 applications are deliverable even in February.
      </p>

      <section className="section" id="compare">
        <div className="section-head">
          <div>
            <p className="eyebrow">Compare</p>
            <h2>What each tier will include</h2>
          </div>
          <p className="lede">
            Written as capabilities rather than a wall of ticks, because the useful question is how much
            of each thing you get — not whether it exists.
          </p>
        </div>

        <div className="table-wrap">
          <table className="compare">
            <thead>
              <tr>
                <th scope="col">Capability</th>
                <th scope="col">Free</th>
                <th scope="col" className="col-featured">
                  Starter
                </th>
                <th scope="col">Pro</th>
              </tr>
            </thead>
            {COMPARISON.map((group) => (
              <tbody key={group.name}>
                <tr className="group-row">
                  <th scope="rowgroup" colSpan={4}>
                    {group.name}
                  </th>
                </tr>
                {group.rows.map((row) => (
                  <tr key={row.label}>
                    <th scope="row">{row.label}</th>
                    {row.values.map((value, index) => (
                      <td key={index} className={value === '—' ? 'absent' : undefined}>
                        {value}
                      </td>
                    ))}
                  </tr>
                ))}
              </tbody>
            ))}
          </table>
        </div>
      </section>

      <section className="section">
        <div className="section-head">
          <div>
            <p className="eyebrow">Included everywhere</p>
            <h2>The parts that are not for sale</h2>
          </div>
        </div>

        <div className="points">
          <div className="point">
            <span className="num">01</span>
            <h3>Gaps stay gaps</h3>
            <p>
              A skill the posting wants and the resume lacks is reported as a gap, on every tier, with no
              upsell that quietly fills it in.
            </p>
          </div>
          <div className="point">
            <span className="num">02</span>
            <h3>Weights stay public</h3>
            <p>
              The five axes and their weights are on the method page. No tier gets a secret model that
              scores you differently.
            </p>
          </div>
          <div className="point">
            <span className="num">03</span>
            <h3>Your text stays yours</h3>
            <p>
              Resume versions are stored on your account so job search and automation can use them. They
              are not training data, and model calls happen only when you press an AI action.
            </p>
          </div>
          <div className="point">
            <span className="num">04</span>
            <h3>Built for more than one market</h3>
            <p>
              The feed carries UK, EU, India, Gulf and remote roles as well as US ones. Location search
              matches the employer's own text, and salary, currency and sponsorship stay as written
              rather than being converted or promised.
            </p>
          </div>
        </div>
      </section>

      <section className="section" id="billing-promise">
        <div className="section-head">
          <div>
            <p className="eyebrow">Billing promise</p>
            <h2>No surprise renewal, and no cancellation maze.</h2>
          </div>
          <p className="lede">
            The most common billing complaint in this category is not the price. It is not being able to
            stop paying. These are the mechanics, not a slogan.
          </p>
        </div>

        <div className="points">
          <div className="point">
            <span className="num">01</span>
            <h3>The price is public</h3>
            <p>
              The monthly or annual amount on this page is the amount Stripe charges. The annual price is
              billed once for the year, and the page says which one you are choosing before checkout.
            </p>
          </div>
          <div className="point">
            <span className="num">02</span>
            <h3>Cancel from Billing &amp; plan</h3>
            <p>
              One button schedules cancellation with Stripe. It stops the next charge and leaves the plan
              and remaining allowance usable until the end of the period you already paid for.
            </p>
          </div>
          <div className="point">
            <span className="num">03</span>
            <h3>A charge after cancellation is a bug</h3>
            <p>
              If a renewal happens after you cancelled, report it and we will refund that charge. We would
              rather fix a billing defect than defend it.
            </p>
          </div>
          <div className="point">
            <span className="num">04</span>
            <h3>Notice before a price change</h3>
            <p>
              A new price applies to new checkouts first. Existing subscribers get notice before a changed
              price applies to their renewal; there is no silent increase at the next invoice.
            </p>
          </div>
        </div>
      </section>

      <section className="section">
        <div className="section-head">
          <div>
            <p className="eyebrow">Questions</p>
            <h2>Before you pay for anything</h2>
          </div>
        </div>

        <div className="faq">
          {FAQ.map((item) => (
            <details key={item.question}>
              <summary>{item.question}</summary>
              <p>{item.answer}</p>
            </details>
          ))}
        </div>
      </section>
    </div>
  )
}
