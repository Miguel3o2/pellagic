import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import DashboardNav from '../components/DashboardNav'
import {
  approveAutomationTask,
  getAutomationTask,
  getSubscription,
  listAutomationTasks,
  setAutomation,
  skipAutomationTask,
  type ApplicationAnswer,
  type AutomationTask,
  type AutomationTaskDetail,
  type AutomationTaskState,
  type Subscription,
} from '../lib/api'
import { track } from '../lib/analytics'

type Note = { tone: 'ok' | 'error' | 'info'; text: string }
type QueueFilter = 'ALL' | 'REVIEW' | 'QUEUED' | 'IN_FLIGHT' | 'SENT' | 'STOPPED'

const STATE_LABEL: Record<AutomationTaskState, string> = {
  PENDING_APPROVAL: 'Waiting for you',
  QUEUED: 'Queued',
  CLAIMED: 'In the browser',
  SUBMITTED: 'Sent',
  FAILED: 'Failed',
  BLOCKED: 'Needs attention',
  SKIPPED: 'Skipped',
}

const STATE_TONE: Record<AutomationTaskState, string> = {
  PENDING_APPROVAL: 'review',
  QUEUED: 'queued',
  CLAIMED: 'claimed',
  SUBMITTED: 'submitted',
  FAILED: 'failed',
  BLOCKED: 'blocked',
  SKIPPED: 'skipped',
}

const STATE_NOTE: Record<AutomationTaskState, string> = {
  PENDING_APPROVAL: 'The packet is frozen. The browser cannot take it until you release it.',
  QUEUED: 'Approved. The extension may claim it on its next check.',
  CLAIMED: 'A browser has this packet under a lease and is filling the real form.',
  SUBMITTED: 'The browser reported the form was sent.',
  FAILED: 'The browser could not send it. The attempt cost no quota.',
  BLOCKED: 'The form asked something the agent could not answer safely.',
  SKIPPED: 'This role will not be attempted again.',
}

const FILTERS: Array<{ id: QueueFilter; label: string }> = [
  { id: 'ALL', label: 'Everything' },
  { id: 'REVIEW', label: 'Waiting for you' },
  { id: 'QUEUED', label: 'Queued' },
  { id: 'IN_FLIGHT', label: 'In the browser' },
  { id: 'SENT', label: 'Sent' },
  { id: 'STOPPED', label: 'Stopped' },
]

const STOPPED_STATES: AutomationTaskState[] = ['FAILED', 'BLOCKED', 'SKIPPED']

function formatStamp(value: string | null) {
  if (!value) return 'just now'
  const date = new Date(value.replace(/\.\d+$/, ''))
  if (Number.isNaN(date.getTime())) return value
  return date.toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' })
}

function formatDate(value: string) {
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value
  return date.toLocaleDateString(undefined, { dateStyle: 'medium' })
}

function countOf(tasks: AutomationTask[], filter: QueueFilter) {
  switch (filter) {
    case 'REVIEW':
      return tasks.filter((task) => task.state === 'PENDING_APPROVAL').length
    case 'QUEUED':
      return tasks.filter((task) => task.state === 'QUEUED').length
    case 'IN_FLIGHT':
      return tasks.filter((task) => task.state === 'CLAIMED').length
    case 'SENT':
      return tasks.filter((task) => task.state === 'SUBMITTED').length
    case 'STOPPED':
      return tasks.filter((task) => STOPPED_STATES.includes(task.state)).length
    default:
      return tasks.length
  }
}

function matchesFilter(task: AutomationTask, filter: QueueFilter) {
  switch (filter) {
    case 'REVIEW':
      return task.state === 'PENDING_APPROVAL'
    case 'QUEUED':
      return task.state === 'QUEUED'
    case 'IN_FLIGHT':
      return task.state === 'CLAIMED'
    case 'SENT':
      return task.state === 'SUBMITTED'
    case 'STOPPED':
      return STOPPED_STATES.includes(task.state)
    default:
      return true
  }
}

function roleName(task: AutomationTask) {
  return task.jobTitle ?? task.company ?? `Role #${task.trackedJobId}`
}

function canSkip(state: AutomationTaskState) {
  return state === 'PENDING_APPROVAL' || state === 'QUEUED' || state === 'FAILED' || state === 'BLOCKED'
}

function meter(value: number, ceiling: number) {
  if (ceiling <= 0) return 0
  return Math.max(0, Math.min(100, Math.round((value / ceiling) * 100)))
}

export default function DashboardAutomation() {
  const [subscription, setSubscription] = useState<Subscription | null>(null)
  const [tasks, setTasks] = useState<AutomationTask[] | null>(null)
  const [loading, setLoading] = useState(true)
  const [refreshing, setRefreshing] = useState(false)
  const [busy, setBusy] = useState<string | null>(null)
  const [note, setNote] = useState<Note | null>(null)
  const [filter, setFilter] = useState<QueueFilter>('ALL')
  const [drawerId, setDrawerId] = useState<number | null>(null)
  const [detail, setDetail] = useState<AutomationTaskDetail | null>(null)
  const [detailLoading, setDetailLoading] = useState(false)
  const [detailError, setDetailError] = useState<string | null>(null)
  const [skipReason, setSkipReason] = useState('')

  const load = useCallback(async (quiet = false) => {
    if (quiet) setRefreshing(true)
    try {
      const [plan, rows] = await Promise.all([getSubscription(), listAutomationTasks()])
      setSubscription(plan)
      setTasks(rows)
      if (!quiet) setNote(null)
    } catch (error) {
      setNote({
        tone: 'error',
        text: error instanceof Error ? error.message : 'Could not load the automation queue',
      })
    } finally {
      setLoading(false)
      setRefreshing(false)
    }
  }, [])

  useEffect(() => {
    void load()
  }, [load])

  // The queue is a live surface: the sweep runs on the server even when this
  // tab is quiet. Refresh while the tab is visible, but never fight the drawer.
  useEffect(() => {
    const timer = window.setInterval(() => {
      if (document.visibilityState === 'visible' && !drawerId) {
        void load(true)
      }
    }, 30000)
    return () => window.clearInterval(timer)
  }, [drawerId, load])

  const counts = useMemo(() => {
    const rows = tasks ?? []
    return {
      ALL: countOf(rows, 'ALL'),
      REVIEW: countOf(rows, 'REVIEW'),
      QUEUED: countOf(rows, 'QUEUED'),
      IN_FLIGHT: countOf(rows, 'IN_FLIGHT'),
      SENT: countOf(rows, 'SENT'),
      STOPPED: countOf(rows, 'STOPPED'),
    } satisfies Record<QueueFilter, number>
  }, [tasks])

  const visible = useMemo(
    () => (tasks ?? []).filter((task) => matchesFilter(task, filter)),
    [tasks, filter]
  )

  const pendingCount = counts.REVIEW
  const canAutomate = Boolean(subscription && subscription.plan !== 'FREE' && subscription.monthlyAllowance > 0)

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
            ? 'Standing instruction on. New packets will stop at the review gate for you.'
            : 'Standing instruction on. The extension may claim queued packets while your browser is open.'
          : 'Standing instruction off. Nothing new will be prepared, and the browser cannot claim the queue.',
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
          ? 'Review gate on. The sweep freezes packets in Waiting for you; the browser cannot take them until you release each one.'
          : 'Review gate off. Queued packets may be sent by the browser without another look.',
      })
    } catch (error) {
      setNote({ tone: 'error', text: error instanceof Error ? error.message : 'Could not update the review gate' })
    } finally {
      setBusy(null)
    }
  }

  const openDrawer = useCallback(async (taskId: number) => {
    setDrawerId(taskId)
    setDetail(null)
    setDetailError(null)
    setSkipReason('')
    setDetailLoading(true)
    try {
      setDetail(await getAutomationTask(taskId))
    } catch (error) {
      setDetailError(error instanceof Error ? error.message : 'Could not open that packet')
    } finally {
      setDetailLoading(false)
    }
  }, [])

  const closeDrawer = useCallback(() => {
    setDrawerId(null)
    setDetail(null)
    setDetailError(null)
    setSkipReason('')
  }, [])

  async function approvePacket(confirmedAnswers: number[]) {
    if (!detail) return
    setBusy('approve')
    setNote(null)
    try {
      const updated = await approveAutomationTask(detail.task.id, confirmedAnswers)
      setTasks((rows) => rows?.map((row) => (row.id === updated.id ? updated : row)) ?? rows)
      if (confirmedAnswers.length > 0) {
        // Confirming a sensitive or legal answer re-freezes the packet and
        // replaces the run hash. Reload so the drawer shows the packet that was
        // actually released, not the pre-confirmation version.
        try {
          setDetail(await getAutomationTask(updated.id))
        } catch {
          setDetail((current) => (current ? { ...current, task: updated } : current))
        }
      } else {
        // Nothing was re-frozen, so the approval response is the current state.
        setDetail((current) => (current ? { ...current, task: updated } : current))
      }
      track('packet_approved', { task_id: updated.id, job_title: updated.jobTitle })
      setNote({
        tone: 'ok',
        text: `${roleName(updated)} is queued. The extension can claim it on its next check.`,
      })
    } catch (error) {
      setNote({ tone: 'error', text: error instanceof Error ? error.message : 'Could not approve that packet' })
    } finally {
      setBusy(null)
    }
  }

  async function skipPacket() {
    if (!detail) return
    setBusy('skip')
    setNote(null)
    try {
      const updated = await skipAutomationTask(detail.task.id, skipReason)
      setTasks((rows) => rows?.map((row) => (row.id === updated.id ? updated : row)) ?? rows)
      track('packet_skipped', { task_id: updated.id, job_title: updated.jobTitle })
      setNote({
        tone: 'info',
        text: `${roleName(updated)} was skipped. The run is cancelled and the reservation is back in your allowance.`,
      })
      closeDrawer()
    } catch (error) {
      setNote({ tone: 'error', text: error instanceof Error ? error.message : 'Could not skip that packet' })
    } finally {
      setBusy(null)
    }
  }

  return (
    <div className="page dashboard-page">
      <div className="page-head dashboard-head">
        <p className="eyebrow">Control room / Automation</p>
        <h1>What the agent prepared, and what still needs your eyes.</h1>
        <p className="lede">
          A sweep freezes one packet per role, in fit order, and never sends it. Your browser is the
          executor. The review gate decides whether a packet waits for you or goes straight to the
          queue.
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

          {loading ? (
            <div className="settings-panel">
              <p className="meta">Reading the queue and the plan…</p>
            </div>
          ) : !subscription ? (
            <div className="empty">
              <h3>The queue could not load.</h3>
              <p className="small">Check that the backend is running, then refresh this page.</p>
              <button className="btn sm" type="button" onClick={() => void load()}>
                Try again
              </button>
            </div>
          ) : (
            <>
              <section className="dash-metrics" aria-label="Quota and queue status">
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
                      ? ` ${subscription.inFlight.toLocaleString()} reserved by the queue.`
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
                    The daily ceiling spreads the allowance out. It resets at midnight server time.
                  </p>
                </article>

                <article className={`dash-metric${pendingCount > 0 ? ' is-attention' : ''}`}>
                  <div className="dash-metric-top">
                    <span>Waiting for you</span>
                    <strong className="tnum">{pendingCount}</strong>
                  </div>
                  <p className="dash-metric-line">
                    {pendingCount > 0
                      ? 'Packets are frozen and cannot be claimed until you release them.'
                      : 'No packet is blocked on a review.'}
                  </p>
                  <button
                    className="link-btn"
                    type="button"
                    onClick={() => setFilter(pendingCount > 0 ? 'REVIEW' : 'ALL')}
                  >
                    {pendingCount > 0 ? 'Show the review queue' : 'Show everything'}
                  </button>
                </article>

                <article className="dash-metric">
                  <div className="dash-metric-top">
                    <span>Browser</span>
                    <strong className="tnum">{counts.IN_FLIGHT}</strong>
                  </div>
                  <p className="dash-metric-line">
                    {counts.IN_FLIGHT > 0
                      ? 'A browser holds a lease on the role and is filling the real form.'
                      : 'No packet is currently open in a browser.'}
                  </p>
                  <p className="meta">
                    Quota period {formatDate(subscription.periodStart)} – {formatDate(subscription.periodEnd)}.
                  </p>
                </article>
              </section>

              <section className="settings-panel dash-controls">
                <header className="settings-head">
                  <h2>The two switches are separate.</h2>
                  <p className="meta">
                    Paying buys an allowance. The standing instruction lets the agent prepare work. The
                    review gate decides whether a prepared packet can leave without you.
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
                            : 'Off. The queue can hold work, but nothing new is prepared.'}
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
                        A paid plan is required. <Link to="/pricing">Compare the plans</Link>.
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
                            ? 'On. Every new packet waits in Waiting for you. The extension cannot claim it.'
                            : 'Off. A prepared packet goes straight to the browser queue.'}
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
                        <strong>Review is required during launch.</strong> Every packet waits for you;
                        unattended submission is off until the review record and a tested stop control
                        justify turning it on.
                      </p>
                    )}
                  </div>
                </div>

                <p className="meta dash-controls-note">
                  Application answers live on <Link to="/account#applications">your account</Link>. A
                  blank answer stops the form; the extension never guesses one.
                </p>
              </section>

              <section className="settings-panel dash-queue">
                <header className="settings-head dash-queue-head">
                  <div>
                    <h2>The queue</h2>
                    <p className="meta">
                      Newest first. A role is attempted once; a skipped reason is kept so the next
                      sweep does not ask again.
                    </p>
                  </div>
                  <button
                    className="btn ghost sm"
                    type="button"
                    disabled={refreshing}
                    onClick={() => void load(true)}
                  >
                    {refreshing ? 'Refreshing…' : 'Refresh queue'}
                  </button>
                </header>

                <div className="track-filters" role="group" aria-label="Filter the queue">
                  {FILTERS.map((item) => (
                    <button
                      key={item.id}
                      type="button"
                      className={`pill${filter === item.id ? ' on' : ''}`}
                      onClick={() => setFilter(item.id)}
                    >
                      {item.label} <span className="n">{counts[item.id]}</span>
                    </button>
                  ))}
                </div>

                {tasks === null ? (
                  <p className="meta">Loading the queue…</p>
                ) : visible.length === 0 ? (
                  <div className="empty">
                    <h3>{tasks.length === 0 ? 'The queue is quiet.' : 'Nothing in this view.'}</h3>
                    <p className="small">
                      {tasks.length === 0
                        ? 'A role enters the queue when it is saved to the tracker, scored at or above the fit threshold, and carries a saved resume. The sweep runs about once a minute.'
                        : 'Pick another filter, or show everything. A packet does not disappear because you changed the view.'}
                    </p>
                    <div className="row">
                      {tasks.length === 0 ? (
                        <>
                          <Link className="btn sm" to="/jobs">
                            Search fit-ready roles
                          </Link>
                          <Link className="btn ghost sm" to="/account#applications">
                            Check application answers
                          </Link>
                        </>
                      ) : (
                        <button className="btn sm" type="button" onClick={() => setFilter('ALL')}>
                          Show everything
                        </button>
                      )}
                    </div>
                  </div>
                ) : (
                  <div className="queue-list">
                    {visible.map((task) => (
                      <article className={`queue-row queue-${STATE_TONE[task.state]}`} key={task.id}>
                        <div className="queue-main">
                          <p className="meta">
                            {task.company ?? 'Unknown company'} · prepared {formatStamp(task.createdAt)}
                          </p>
                          <h3>{roleName(task)}</h3>
                          <div className="queue-meta">
                            <span className={`queue-pill ${STATE_TONE[task.state]}`}>
                              {STATE_LABEL[task.state]}
                            </span>
                            {task.attempts > 0 && <span className="tag">{task.attempts} claim(s)</span>}
                            {task.state === 'CLAIMED' && task.leaseUntil && (
                              <span className="tag">lease until {formatStamp(task.leaseUntil)}</span>
                            )}
                            {task.runId && <span className="tag">run #{task.runId}</span>}
                          </div>
                          <p className="queue-note">{STATE_NOTE[task.state]}</p>
                          {task.lastError && <p className="queue-reason">{task.lastError}</p>}
                        </div>
                        <div className="queue-side">
                          {task.jobUrl && (
                            <a
                              className="meta queue-link"
                              href={task.jobUrl}
                              target="_blank"
                              rel="noreferrer noopener"
                            >
                              Open posting
                            </a>
                          )}
                          {task.runId ? (
                            <button
                              className={`btn sm ${task.state === 'PENDING_APPROVAL' ? '' : 'ghost'}`}
                              type="button"
                              onClick={() => void openDrawer(task.id)}
                            >
                              {task.state === 'PENDING_APPROVAL' ? 'Review packet' : 'Inspect packet'}
                            </button>
                          ) : (
                            <span className="meta">No packet was prepared.</span>
                          )}
                        </div>
                      </article>
                    ))}
                  </div>
                )}
              </section>
            </>
          )}
        </div>
      </div>

      {drawerId !== null && (
        <PacketDrawer
          detail={detail}
          loading={detailLoading}
          error={detailError}
          busy={busy === 'approve' || busy === 'skip'}
          skipReason={skipReason}
          onSkipReason={setSkipReason}
          onClose={closeDrawer}
          onApprove={(confirmed) => void approvePacket(confirmed)}
          onSkip={() => void skipPacket()}
        />
      )}
    </div>
  )
}

interface PacketDrawerProps {
  detail: AutomationTaskDetail | null
  loading: boolean
  error: string | null
  busy: boolean
  skipReason: string
  onSkipReason: (value: string) => void
  onClose: () => void
  onApprove: (confirmedAnswers: number[]) => void
  onSkip: () => void
}

function PacketDrawer({
  detail,
  loading,
  error,
  busy,
  skipReason,
  onSkipReason,
  onClose,
  onApprove,
  onSkip,
}: PacketDrawerProps) {
  const panel = useRef<HTMLElement>(null)
  const [confirmed, setConfirmed] = useState<Set<number>>(() => new Set())
  const packetHash = detail?.application?.run?.packetHash

  useEffect(() => {
    setConfirmed(new Set())
  }, [packetHash, detail?.task.id])

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose()
    }
    document.addEventListener('keydown', onKeyDown)
    const previous = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    panel.current?.focus()
    return () => {
      document.removeEventListener('keydown', onKeyDown)
      document.body.style.overflow = previous
    }
  }, [onClose])

  const task = detail?.task
  const packet = detail?.application?.packet
  const run = detail?.application?.run
  const canApprove = task?.state === 'PENDING_APPROVAL'
  const showSkip = Boolean(task && canSkip(task.state))
  const skipLabel = task && (task.state === 'FAILED' || task.state === 'BLOCKED') ? 'Dismiss packet' : 'Skip packet'
  const answers = packet?.answers ?? []
  const changes = packet?.changes ?? []
  const flags = packet?.flags ?? []
  const violations = packet?.validationViolations ?? []
  const needsConfirmation = (answer: ApplicationAnswer) =>
    answer.questionKind === 'SENSITIVE' || answer.questionKind === 'LEGAL_ATTESTATION'
  const isConfirmed = (answer: ApplicationAnswer, index: number) =>
    Boolean(answer.explicitlyConfirmed) || confirmed.has(index)
  const pending = answers
    .map((answer, index) => ({ answer, index }))
    .filter(({ answer, index }) => needsConfirmation(answer) && !isConfirmed(answer, index))
  const sensitiveTotal = answers.filter(needsConfirmation).length
  const evidenceBacked = changes.filter((change) => Boolean(change.evidence?.trim())).length
  const aiRefused = packet?.compositionStatus === 'FALLBACK' || violations.length > 0
  const compositionLabel =
    packet?.compositionStatus === 'COMPOSED'
      ? 'AI draft passed the evidence check'
      : aiRefused
        ? 'AI draft refused'
        : 'Deterministic packet'
  const canRelease = canApprove && pending.length === 0
  const toggleConfirmation = (index: number) => {
    setConfirmed((current) => {
      const next = new Set(current)
      if (next.has(index)) next.delete(index)
      else next.add(index)
      return next
    })
  }

  return (
    <div
      className="drawer-backdrop"
      role="presentation"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) onClose()
      }}
    >
      <aside
        className="packet-drawer"
        role="dialog"
        aria-modal="true"
        aria-labelledby="packet-title"
        tabIndex={-1}
        ref={panel}
      >
        <header className="packet-head">
          <div>
            <p className="eyebrow">Frozen packet</p>
            <h2 id="packet-title">{task ? roleName(task) : 'Opening packet…'}</h2>
            <p className="meta">
              {task?.company ?? 'Unknown company'}
              {run ? ` · run #${run.id} · hash ${run.packetHash.slice(0, 12)}…` : ''}
            </p>
          </div>
          <button className="btn ghost sm" type="button" onClick={onClose}>
            Close
          </button>
        </header>

        {loading && <p className="meta">Reading the frozen packet…</p>}
        {error && (
          <p className="status error" role="alert">
            <span>{error}</span>
          </p>
        )}

        {detail && (
          <>
            <div className="packet-status">
              <span className={`queue-pill ${STATE_TONE[detail.task.state]}`}>
                {STATE_LABEL[detail.task.state]}
              </span>
              <span className="meta">{STATE_NOTE[detail.task.state]}</span>
            </div>

            {detail.task.lastError && <p className="queue-reason">{detail.task.lastError}</p>}

            {packet ? (
              <>
                <section className="packet-block packet-trust">
                  <div className="packet-block-head">
                    <h3>Trust summary</h3>
                    <span className="meta">what is verified before you release it</span>
                  </div>
                  <div className="packet-trust-grid">
                    <div className="packet-trust-item">
                      <strong>
                        {changes.length === 0
                          ? 'No resume edits'
                          : `${evidenceBacked}/${changes.length} edits name their evidence`}
                      </strong>
                      <p className="meta">
                        {changes.length === 0
                          ? 'The resume is sent unchanged.'
                          : 'Every change shows the before text, the after text, and the line it came from.'}
                      </p>
                    </div>
                    <div className={`packet-trust-item${aiRefused ? ' warn' : ''}`}>
                      <strong>{compositionLabel}</strong>
                      <p className="meta">
                        {violations.length > 0
                          ? `${violations.length} violation${
                              violations.length === 1 ? '' : 's'
                            }; nothing from that draft is in this packet.`
                          : 'No model-written addition is applied silently.'}
                      </p>
                    </div>
                    <div className={`packet-trust-item${pending.length > 0 ? ' warn' : ''}`}>
                      <strong>
                        {sensitiveTotal === 0
                          ? 'No sensitive answers'
                          : `${sensitiveTotal - pending.length}/${sensitiveTotal} sensitive or legal answers confirmed`}
                      </strong>
                      <p className="meta">
                        {sensitiveTotal === 0
                          ? 'Nothing sensitive or legal is drafted for this packet.'
                          : 'Legal attestations are never auto-checked. Confirm each one here and tick it yourself on the form.'}
                      </p>
                    </div>
                  </div>
                </section>

                <section className="packet-block">
                  <div className="packet-block-head">
                    <h3>How this packet was made</h3>
                    <span className="meta">
                      {packet.compositionStatus === 'COMPOSED'
                        ? `${packet.model ?? 'model'} · prompt ${packet.promptVersion ?? '—'} · ${packet.tokenCost ?? 0} tokens`
                        : packet.compositionStatus === 'FALLBACK'
                          ? 'AI draft refused; the deterministic packet was kept'
                          : 'Deterministic packet; the AI composer is off'}
                    </span>
                  </div>
                  {flags.length > 0 && (
                    <div className="packet-flags">
                      {flags.map((flag) => (
                        <span className="packet-flag" key={flag}>
                          {flag.replaceAll('_', ' ')}
                        </span>
                      ))}
                    </div>
                  )}
                  {violations.length > 0 && (
                    <div className="packet-violations">
                      <p className="meta">
                        The AI draft was refused for these reasons. Nothing from it is in the packet.
                      </p>
                      <ul>
                        {violations.map((violation) => (
                          <li key={violation}>{violation}</li>
                        ))}
                      </ul>
                    </div>
                  )}
                </section>

                {changes.length > 0 && (
                  <section className="packet-block">
                    <div className="packet-block-head">
                      <h3>Resume changes</h3>
                      <span className="meta">every change names the line it came from</span>
                    </div>
                    <div className="packet-changes">
                      {changes.map((change, index) => (
                        <article className="packet-change" key={`${change.kind}-${index}`}>
                          <div className="packet-change-head">
                            <span className="packet-flag">{change.kind.replaceAll('_', ' ').toLowerCase()}</span>
                            <span className="meta">{Math.round(change.confidence * 100)}% confidence</span>
                            {change.requiresUserAcceptance && (
                              <span className="packet-flag warn">needs your acceptance</span>
                            )}
                          </div>
                          <p className="packet-change-before">{change.before || '(new line)'}</p>
                          <p className="packet-change-after">{change.after || '(removed)'}</p>
                          {change.evidence && <p className="meta">Evidence: {change.evidence}</p>}
                        </article>
                      ))}
                    </div>
                  </section>
                )}

                <section className="packet-block">
                  <div className="packet-block-head">
                    <h3>Cover letter</h3>
                    <span className="meta">the exact text the form will carry</span>
                  </div>
                  <pre className="packet-text">
                    {packet.coverLetter?.trim() || 'No cover letter is attached to this packet.'}
                  </pre>
                </section>

                <section className="packet-block">
                  <div className="packet-block-head">
                    <h3>Resume to send</h3>
                    <span className="meta">
                      {packet.resumeName} · {packet.resumeContent.length.toLocaleString()} characters
                    </span>
                  </div>
                  <pre className="packet-text">{packet.resumeContent}</pre>
                </section>

                {answers.length > 0 && (
                  <section className="packet-block">
                    <div className="packet-block-head">
                      <h3>Answers on the form</h3>
                      <span className="meta">
                        AI drafts show their evidence; sensitive and legal items need your confirmation
                      </span>
                    </div>
                    <div className="packet-answers">
                      {answers.map((answer, index) => {
                        const confirmationNeeded = needsConfirmation(answer)
                        const confirmedNow = isConfirmed(answer, index)
                        return (
                          <article
                            className={`packet-answer${confirmationNeeded ? ' sensitive' : ''}`}
                            key={`${answer.question}-${index}`}
                          >
                            <div className="packet-answer-head">
                              <h4>{answer.question}</h4>
                              <span className="meta">
                                {answer.questionKind?.replaceAll('_', ' ').toLowerCase() ?? 'unknown'}
                              </span>
                            </div>
                            <p className="packet-answer-text">
                              {answer.answer?.trim() ||
                                'No answer drafted. This one is yours to fill in on the form.'}
                            </p>
                            <div className="packet-answer-meta">
                              {answer.source && <span>source: {answer.source.toLowerCase()}</span>}
                              {typeof answer.confidence === 'number' && (
                                <span>{Math.round(answer.confidence * 100)}% confidence</span>
                              )}
                              {(answer.flags ?? []).map((flag) => (
                                <span className="packet-flag" key={flag}>
                                  {flag.replaceAll('_', ' ')}
                                </span>
                              ))}
                            </div>
                            {(answer.evidence ?? []).length > 0 && (
                              <ul className="packet-evidence">
                                {(answer.evidence ?? []).map((line) => (
                                  <li key={line}>{line}</li>
                                ))}
                              </ul>
                            )}
                            {confirmationNeeded && (
                              <label className="packet-confirm">
                                <input
                                  type="checkbox"
                                  checked={confirmedNow}
                                  disabled={Boolean(answer.explicitlyConfirmed)}
                                  onChange={() => toggleConfirmation(index)}
                                />
                                <span>
                                  {answer.questionKind === 'LEGAL_ATTESTATION'
                                    ? 'I have read this attestation. I will check it myself on the form; the extension never checks legal boxes.'
                                    : 'I confirm this sensitive answer is accurate and I want it used.'}
                                  {answer.explicitlyConfirmed ? ' (already confirmed)' : ''}
                                </span>
                              </label>
                            )}
                          </article>
                        )
                      })}
                    </div>
                  </section>
                )}
              </>
            ) : (
              <p className="note">
                This task has no packet. It was skipped before an application was prepared, so there
                is nothing to review.
              </p>
            )}

            {showSkip && (
              <label className="field packet-reason">
                <span>Why are you skipping it? (optional)</span>
                <textarea
                  rows={2}
                  value={skipReason}
                  onChange={(event) => onSkipReason(event.target.value)}
                  placeholder="A line for the history: what did you not want to send?"
                />
              </label>
            )}

            <footer className="packet-actions">
              {canApprove && pending.length > 0 && (
                <p className="meta packet-confirm-note">
                  Confirm {pending.length} sensitive or legal answer{pending.length === 1 ? '' : 's'} above
                  before releasing this packet.
                </p>
              )}
              {canApprove && (
                <button
                  className="btn"
                  type="button"
                  disabled={busy || !canRelease}
                  onClick={() => onApprove([...confirmed])}
                >
                  {busy ? 'Releasing…' : 'Approve and queue'}
                </button>
              )}
              {showSkip && (
                <button className="btn danger" type="button" disabled={busy} onClick={onSkip}>
                  {busy ? 'Working…' : skipLabel}
                </button>
              )}
              <button className="btn ghost" type="button" onClick={onClose}>
                Close
              </button>
            </footer>
          </>
        )}
      </aside>
    </div>
  )
}
