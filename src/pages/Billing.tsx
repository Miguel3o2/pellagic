import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import DashboardNav from '../components/DashboardNav'
import {
  cancelSubscriptionAtPeriodEnd,
  getConfig,
  getSubscription,
  openBillingPortal,
  setAutomation,
  type AppConfig,
  type Subscription,
} from '../lib/api'
import { track } from '../lib/analytics'

type Note = { tone: 'ok' | 'error' | 'info'; text: string }

const PLAN_LABEL: Record<Subscription['plan'], string> = {
  FREE: 'Free',
  STARTER: 'Starter',
  PRO: 'Pro',
}

function formatDate(value: string) {
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value
  return date.toLocaleDateString(undefined, { dateStyle: 'medium' })
}

function meter(value: number, ceiling: number) {
  if (ceiling <= 0) return 0
  return Math.max(0, Math.min(100, Math.round((value / ceiling) * 100)))
}

export default function Billing() {
  const [subscription, setSubscription] = useState<Subscription | null>(null)
  const [config, setConfig] = useState<AppConfig | null>(null)
  const [loading, setLoading] = useState(true)
  const [busy, setBusy] = useState<string | null>(null)
  const [note, setNote] = useState<Note | null>(null)

  useEffect(() => {
    let active = true
    void Promise.all([getSubscription(), getConfig()])
      .then(([plan, runtime]) => {
        if (!active) return
        setSubscription(plan)
        setConfig(runtime)
        track('billing_viewed', { plan: plan.plan, status: plan.status })
      })
      .catch((error: unknown) => {
        if (active) {
          setNote({ tone: 'error', text: error instanceof Error ? error.message : 'Could not load billing' })
        }
      })
      .finally(() => {
        if (active) setLoading(false)
      })
    return () => {
      active = false
    }
  }, [])

  async function manageBilling() {
    setBusy('billing')
    setNote(null)
    try {
      const result = await openBillingPortal()
      track('portal_opened')
      window.location.href = result.url
    } catch (error) {
      setNote({ tone: 'error', text: error instanceof Error ? error.message : 'Could not open the billing portal' })
      setBusy(null)
    }
  }

  async function cancelPlan() {
    if (!subscription) return
    const when = subscription.billingPeriodEnd
      ? ` on ${formatDate(subscription.billingPeriodEnd)}`
      : ' at the end of the current paid period'
    if (
      !window.confirm(
        `Schedule cancellation${when}? You keep the plan and allowance until then, and Stripe will not renew it.`
      )
    ) {
      return
    }
    setBusy('cancel')
    setNote(null)
    try {
      const updated = await cancelSubscriptionAtPeriodEnd()
      setSubscription(updated)
      track('subscription_cancelled', { plan: updated.plan })
      setNote({
        tone: 'ok',
        text: `Cancellation scheduled${when}. You will not be charged again, and the plan stays usable until then.`,
      })
    } catch (error) {
      setNote({
        tone: 'error',
        text: error instanceof Error ? error.message : 'Could not schedule the cancellation',
      })
    } finally {
      setBusy(null)
    }
  }

  async function toggleAutomation() {
    if (!subscription) return
    const next = !subscription.automationEnabled
    setBusy('automation')
    setNote(null)
    try {
      const updated = await setAutomation(next, subscription.approvalRequired)
      setSubscription(updated)
      track('automation_toggled', { enabled: next, plan: updated.plan, review_gate: updated.approvalRequired })
      setNote({
        tone: 'ok',
        text: next
          ? updated.approvalRequired
            ? 'Standing instruction on. New packets stop at the review gate for you.'
            : 'Standing instruction on. The extension may send queued applications while this browser is open.'
          : 'Standing instruction off. Nothing new will be prepared, and nothing is sent without you turning it back on.',
      })
    } catch (error) {
      setNote({ tone: 'error', text: error instanceof Error ? error.message : 'Could not update automation' })
    } finally {
      setBusy(null)
    }
  }

  async function toggleApproval() {
    if (!subscription) return
    const next = !subscription.approvalRequired
    setBusy('approval')
    setNote(null)
    try {
      const updated = await setAutomation(subscription.automationEnabled, next)
      setSubscription(updated)
      track('approval_gate_toggled', { required: next, automation_enabled: updated.automationEnabled })
      setNote({
        tone: 'ok',
        text: next
          ? 'Review gate on. Every new packet waits in the automation queue until you release it.'
          : 'Review gate off. A prepared packet can go straight to the browser queue.',
      })
    } catch (error) {
      setNote({ tone: 'error', text: error instanceof Error ? error.message : 'Could not update the review gate' })
    } finally {
      setBusy(null)
    }
  }

  if (loading) {
    return (
      <div className="page dashboard-page">
        <div className="page-head dashboard-head">
          <p className="eyebrow">Control room / Plan</p>
          <h1>Reading the allowance…</h1>
        </div>
      </div>
    )
  }

  const billingEnabled = config?.billing.enabled === true
  const canAutomate = Boolean(subscription && subscription.plan !== 'FREE' && subscription.monthlyAllowance > 0)

  return (
    <div className="page dashboard-page">
      <div className="page-head dashboard-head">
        <p className="eyebrow">Control room / Plan</p>
        <h1>The allowance, and what may spend it.</h1>
        <p className="lede">
          The plan is the allowance. The standing instruction is the consent to prepare work. The
          review gate is the separate decision to look at each packet before it leaves. Paying does not
          collapse those three facts into one.
        </p>
      </div>

      <div className="dashboard">
        <DashboardNav />

        <div className="dashboard-main">
          {note && (
            <p className={`status ${note.tone}`} role={note.tone === 'error' ? 'alert' : 'status'}>
              <span>{note.text}</span>
            </p>
          )}

          {!subscription ? (
            <div className="empty">
              <h3>No plan could be loaded.</h3>
              <p className="small">Check that the backend is running, then refresh this page.</p>
              <Link className="btn sm" to="/pricing">
                Compare plans
              </Link>
            </div>
          ) : (
            <>
              <section className="dash-metrics" aria-label="Plan and quota">
                <article className="dash-metric">
                  <div className="dash-metric-top">
                    <span>Plan</span>
                    <strong>{PLAN_LABEL[subscription.plan]}</strong>
                  </div>
                  <p className="dash-metric-line">
                    {subscription.cancelAtPeriodEnd
                      ? `Cancellation scheduled. The plan stays usable until ${
                          subscription.billingPeriodEnd
                            ? formatDate(subscription.billingPeriodEnd)
                            : 'the end of the paid period'
                        }, and there is no next charge.`
                      : subscription.status === 'ACTIVE'
                        ? 'Active. The allowance below is available to the automation engine.'
                        : 'Paused. The plan is remembered, but the engine will not spend it.'}
                  </p>
                  <p className="meta">
                    Quota period {formatDate(subscription.periodStart)} – {formatDate(subscription.periodEnd)}.
                  </p>
                </article>

                <article className="dash-metric">
                  <div className="dash-metric-top">
                    <span>This month</span>
                    <strong className="tnum">
                      {subscription.remaining.toLocaleString()}
                      <small> left</small>
                    </strong>
                  </div>
                  <div className="dash-meter" aria-hidden="true">
                    <span style={{ width: `${meter(subscription.used, subscription.monthlyAllowance)}%` }} />
                  </div>
                  <p className="meta">
                    {subscription.used.toLocaleString()} sent of {subscription.monthlyAllowance.toLocaleString()}.
                    {subscription.inFlight > 0
                      ? ` ${subscription.inFlight.toLocaleString()} reserved by prepared packets.`
                      : ' Nothing reserved.'}
                  </p>
                </article>

                <article className="dash-metric">
                  <div className="dash-metric-top">
                    <span>Today</span>
                    <strong className="tnum">
                      {subscription.dailyUsed}
                      <small> / {subscription.dailyLimit}</small>
                    </strong>
                  </div>
                  <div className="dash-meter" aria-hidden="true">
                    <span style={{ width: `${meter(subscription.dailyUsed, subscription.dailyLimit)}%` }} />
                  </div>
                  <p className="meta">
                    The daily ceiling spreads the monthly allowance out. It resets at midnight server
                    time.
                  </p>
                </article>

                <article className={`dash-metric${subscription.approvalRequired ? ' is-attention' : ''}`}>
                  <div className="dash-metric-top">
                    <span>Review gate</span>
                    <strong>{subscription.approvalRequired ? 'On' : 'Off'}</strong>
                  </div>
                  <p className="dash-metric-line">
                    {subscription.approvalRequired
                      ? 'New packets wait for you in the automation queue.'
                      : 'Prepared packets may go straight to the browser queue.'}
                  </p>
                  <Link className="link-btn" to="/dashboard/automation">
                    Open the queue
                  </Link>
                </article>
              </section>

              <section className="settings-panel">
                <header className="settings-head">
                  <h2>Standing instruction and review gate</h2>
                  <p className="meta">
                    Automation may prepare work only while the standing instruction is on. The review
                    gate decides whether a prepared packet waits for you. Both can be changed without
                    cancelling the plan.
                  </p>
                </header>

                <div className="dash-switch-grid">
                  <div className={`dash-switch${subscription.automationEnabled ? ' is-on' : ''}`}>
                    <div className="dash-switch-head">
                      <span className="dash-dot" aria-hidden="true" />
                      <div>
                        <h3>Standing instruction</h3>
                        <p className="meta">
                          {subscription.automationEnabled
                            ? 'On. The sweep may prepare applications for fit-ready roles.'
                            : 'Off. Nothing new is prepared.'}
                        </p>
                      </div>
                    </div>
                    <button
                      type="button"
                      className={`btn sm ${subscription.automationEnabled ? 'ghost' : ''}`}
                      disabled={busy === 'automation' || !canAutomate}
                      onClick={() => void toggleAutomation()}
                    >
                      {busy === 'automation'
                        ? 'Updating…'
                        : subscription.automationEnabled
                          ? 'Turn automation off'
                          : 'Turn automation on'}
                    </button>
                    {!canAutomate && (
                      <p className="meta">
                        A paid plan is required before automation can be enabled.{' '}
                        <Link to="/pricing">Compare the plans</Link>.
                      </p>
                    )}
                  </div>

                  <div className={`dash-switch${subscription.approvalRequired ? ' is-on' : ''}`}>
                    <div className="dash-switch-head">
                      <span className="dash-dot" aria-hidden="true" />
                      <div>
                        <h3>Review gate</h3>
                        <p className="meta">
                          {subscription.approvalRequired
                            ? 'On. A person releases each new packet before the browser may claim it.'
                            : 'Off. A prepared packet can be claimed as soon as it is queued.'}
                        </p>
                      </div>
                    </div>
                    <button
                      type="button"
                      className={`btn sm ${subscription.approvalRequired ? 'ghost' : ''}`}
                      disabled={busy === 'approval' || !subscription.unattendedAllowed}
                      onClick={() => void toggleApproval()}
                      hidden={!subscription.unattendedAllowed}
                    >
                      {busy === 'approval'
                        ? 'Updating…'
                        : subscription.approvalRequired
                          ? 'Let packets go straight through'
                          : 'Review each packet first'}
                    </button>
                    {!subscription.unattendedAllowed && (
                      <p className="meta">
                        <strong>Review is required during launch.</strong> Every prepared packet waits
                        for you. Unattended submission stays off until the review record and a tested
                        stop control justify turning it on.
                      </p>
                    )}
                  </div>
                </div>
              </section>

              <section className="settings-panel">
                <header className="settings-head">
                  <h2>Billing</h2>
                  <p className="meta">
                    {billingEnabled
                      ? 'Stripe Checkout and the customer portal are connected on this server.'
                      : 'Billing is not connected on this server. Plans are assigned by the operator, and no card form is shown.'}
                  </p>
                </header>

                <div className="row">
                  <Link className="btn" to="/pricing">
                    {subscription.plan === 'FREE' ? 'Choose a plan' : 'Change plan'}
                  </Link>
                  {subscription.billingManaged && billingEnabled && (
                    <button
                      type="button"
                      className="btn ghost"
                      disabled={busy === 'billing'}
                      onClick={() => void manageBilling()}
                    >
                      {busy === 'billing' ? 'Opening…' : 'Manage billing'}
                    </button>
                  )}
                  {subscription.billingManaged &&
                    billingEnabled &&
                    subscription.plan !== 'FREE' &&
                    !subscription.cancelAtPeriodEnd && (
                      <button
                        type="button"
                        className="btn quiet"
                        disabled={busy === 'cancel'}
                        onClick={() => void cancelPlan()}
                      >
                        {busy === 'cancel' ? 'Scheduling…' : 'Cancel at period end'}
                      </button>
                    )}
                </div>

                {subscription.cancelAtPeriodEnd && (
                  <p className="note" style={{ marginTop: '1rem' }}>
                    <strong>No next charge.</strong> Cancellation is scheduled
                    {subscription.billingPeriodEnd
                      ? ` for ${formatDate(subscription.billingPeriodEnd)}`
                      : ' for the end of the current paid period'}
                    . You keep the plan and the remaining allowance until then. You can still open
                    Stripe to change the card or undo the cancellation before that date.
                  </p>
                )}

                {billingEnabled && (
                  <ul className="billing-promise">
                    <li>Cancel yourself from this page. No support email, no retention call.</li>
                    <li>
                      Cancellation stops the next charge. Access continues to the end of the period you
                      already paid for.
                    </li>
                    <li>
                      The price on the pricing page is the price Stripe charges. We will tell you before a
                      price change applies to an existing subscription.
                    </li>
                    <li>
                      A charge after you cancel is a bug, not a policy. Report it and we will refund that
                      charge.
                    </li>
                  </ul>
                )}

                {!billingEnabled && (
                  <p className="note" style={{ marginTop: '1rem' }}>
                    The server is missing at least one Stripe value: secret key, webhook secret, or a
                    monthly/annual price id. Until all of them are present, this page deliberately shows
                    no payment form that could not complete.
                  </p>
                )}
              </section>
            </>
          )}

          <p className="meta dashboard-legal">
            Read the <Link to="/privacy">Privacy Policy</Link>, <Link to="/terms">Terms of Service</Link>{' '}
            and <Link to="/dpa">Data Processing Addendum</Link>. All three are drafts awaiting legal
            review.
          </p>
        </div>
      </div>
    </div>
  )
}
