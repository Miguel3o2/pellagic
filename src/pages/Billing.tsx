import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import {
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

export default function Billing() {
  const [subscription, setSubscription] = useState<Subscription | null>(null)
  const [config, setConfig] = useState<AppConfig | null>(null)
  const [loading, setLoading] = useState(true)
  const [busy, setBusy] = useState(false)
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
    setBusy(true)
    setNote(null)
    try {
      const result = await openBillingPortal()
      track('portal_opened')
      window.location.href = result.url
    } catch (error) {
      setNote({ tone: 'error', text: error instanceof Error ? error.message : 'Could not open the billing portal' })
      setBusy(false)
    }
  }

  async function toggleAutomation() {
    if (!subscription) return
    const next = !subscription.automationEnabled
    setBusy(true)
    setNote(null)
    try {
      const updated = await setAutomation(next)
      setSubscription(updated)
      track('automation_toggled', { enabled: next, plan: updated.plan })
      setNote({
        tone: 'ok',
        text: next
          ? 'Standing instruction on. The extension may send queued applications while this browser is open.'
          : 'Standing instruction off. Nothing will be sent without you turning it back on.',
      })
    } catch (error) {
      setNote({ tone: 'error', text: error instanceof Error ? error.message : 'Could not update automation' })
    } finally {
      setBusy(false)
    }
  }

  if (loading) {
    return (
      <div className="page">
        <div className="page-head">
          <p className="eyebrow">Billing</p>
          <h1>Loading your plan…</h1>
        </div>
      </div>
    )
  }

  const billingEnabled = config?.billing.enabled === true
  const canAutomate = Boolean(subscription && subscription.plan !== 'FREE' && subscription.monthlyAllowance > 0)

  return (
    <div className="page">
      <div className="page-head">
        <p className="eyebrow">Billing &amp; plan</p>
        <h1>What this account may spend.</h1>
        <p className="lede">
          The plan is the allowance. The standing instruction is separate: paying for applications does
          not authorise the browser to send them without you turning automation on.
        </p>
      </div>

      {note && (
        <p className={`status ${note.tone}`} role="status">
          <span>{note.text}</span>
        </p>
      )}

      {!subscription ? (
        <p className="note">No subscription could be loaded for this account.</p>
      ) : (
        <>
          <section className="settings-panel">
            <header className="settings-head">
              <h2>{PLAN_LABEL[subscription.plan]} plan</h2>
              <p className="meta">
                {subscription.status === 'ACTIVE'
                  ? 'Active. The allowance below is available to the automation engine.'
                  : 'Paused. The plan is remembered, but the engine will not spend it.'}
              </p>
            </header>

            <div className="stat-row">
              <div className="stat-card">
                <b className="tnum">{subscription.monthlyAllowance.toLocaleString()}</b>
                <span>applications a month</span>
              </div>
              <div className="stat-card">
                <b className="tnum">{subscription.used.toLocaleString()}</b>
                <span>sent this period</span>
              </div>
              <div className="stat-card">
                <b className="tnum">{subscription.remaining.toLocaleString()}</b>
                <span>remaining</span>
              </div>
              <div className="stat-card">
                <b className="tnum">{subscription.dailyLimit}</b>
                <span>daily ceiling</span>
              </div>
            </div>

            <p className="meta">
              Quota period {formatDate(subscription.periodStart)} – {formatDate(subscription.periodEnd)}.
              {subscription.inFlight > 0
                ? ` ${subscription.inFlight} prepared application${subscription.inFlight === 1 ? '' : 's'} are already reserved.`
                : ''}
            </p>

            <div className="row">
              <Link className="btn" to="/pricing">
                {subscription.plan === 'FREE' ? 'Choose a plan' : 'Change plan'}
              </Link>
              {subscription.billingManaged && billingEnabled && (
                <button type="button" className="btn ghost" disabled={busy} onClick={() => void manageBilling()}>
                  {busy ? 'Opening…' : 'Manage billing'}
                </button>
              )}
            </div>

            {!billingEnabled && (
              <p className="note">
                Billing is not connected on this server. Plans are assigned by the operator, and no card
                form is shown here.
              </p>
            )}
          </section>

          <section className="settings-panel">
            <header className="settings-head">
              <h2>Standing instruction</h2>
              <p className="meta">
                This is the consent to send applications without reviewing each packet. It is not the same
                as paying for an allowance, and it can be turned off without cancelling a plan.
              </p>
            </header>

            <div className="row">
              <button
                type="button"
                className={`btn ${subscription.automationEnabled ? 'ghost' : ''}`}
                disabled={busy || !canAutomate}
                onClick={() => void toggleAutomation()}
              >
                {subscription.automationEnabled ? 'Turn automation off' : 'Turn automation on'}
              </button>
              <span className="meta">
                {canAutomate
                  ? subscription.automationEnabled
                    ? 'On. The extension may claim queued tasks.'
                    : 'Off. The queue can prepare work, but nothing is sent.'
                  : 'A paid plan is required before automation can be enabled.'}
              </span>
            </div>
          </section>
        </>
      )}

      <p className="meta" style={{ marginTop: '1.5rem' }}>
        Read the <Link to="/privacy">Privacy Policy</Link>, <Link to="/terms">Terms of Service</Link> and{' '}
        <Link to="/dpa">Data Processing Addendum</Link>. All three are drafts awaiting legal review.
      </p>
    </div>
  )
}
