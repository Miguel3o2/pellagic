import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import DashboardNav from '../components/DashboardNav'
import {
  getApplication,
  getApplicationCosts,
  getApplicationEvents,
  listApplications,
  listAutomationTasks,
  type AiUsageEvent,
  type AiUsageSummary,
  type ApplicationAnswer,
  type ApplicationPacket,
  type ApplicationRun,
  type ApplicationRunDetail,
  type ApplicationRunEvent,
  type ApplicationRunState,
  type AutomationTask,
  type AutomationTaskState,
} from '../lib/api'

type Note = { tone: 'ok' | 'error' | 'info'; text: string }
type AuditFilter = 'ALL' | ApplicationRunState

const RUN_STATE_LABEL: Record<ApplicationRunState, string> = {
  PREPARED: 'Waiting for you',
  CONFIRMED: 'Authorized',
  SUBMITTED: 'Submitted',
  FAILED: 'Failed',
  CANCELLED: 'Cancelled',
}

const RUN_STATE_TONE: Record<ApplicationRunState, string> = {
  PREPARED: 'review',
  CONFIRMED: 'queued',
  SUBMITTED: 'submitted',
  FAILED: 'failed',
  CANCELLED: 'skipped',
}

const RUN_STATE_NOTE: Record<ApplicationRunState, string> = {
  PREPARED: 'The packet is frozen and waits at the review gate. Nothing has been sent.',
  CONFIRMED: 'You authorized this exact packet. It may now be claimed by your browser.',
  SUBMITTED: 'The browser reported that the real form was sent.',
  FAILED: 'The browser could not finish the submission. The attempt is closed.',
  CANCELLED: 'The attempt was stopped before it could be sent.',
}

const TASK_STATE_LABEL: Record<AutomationTaskState, string> = {
  PENDING_APPROVAL: 'waiting for you',
  QUEUED: 'queued',
  CLAIMED: 'in the browser',
  SUBMITTED: 'sent',
  FAILED: 'failed',
  BLOCKED: 'needs attention',
  SKIPPED: 'skipped',
}

const TASK_STATE_TONE: Record<AutomationTaskState, string> = {
  PENDING_APPROVAL: 'review',
  QUEUED: 'queued',
  CLAIMED: 'claimed',
  SUBMITTED: 'submitted',
  FAILED: 'failed',
  BLOCKED: 'blocked',
  SKIPPED: 'skipped',
}

const EVENT_LABEL: Record<string, string> = {
  PREPARED: 'Packet prepared',
  COMPOSED: 'AI composition',
  COMPOSITION_FAILED: 'AI draft refused',
  CONFIRMED: 'Authorized',
  USER_EDITED_PACKET: 'Sensitive or legal answers confirmed',
  SUBMITTED: 'Submitted',
  FAILED: 'Failed',
  CANCELLED: 'Cancelled',
}

const EVENT_TONE: Record<string, string> = {
  PREPARED: 'queued',
  COMPOSED: 'queued',
  COMPOSITION_FAILED: 'blocked',
  CONFIRMED: 'claimed',
  USER_EDITED_PACKET: 'review',
  SUBMITTED: 'submitted',
  FAILED: 'failed',
  CANCELLED: 'skipped',
}

const FILTERS: Array<{ id: AuditFilter; label: string }> = [
  { id: 'ALL', label: 'Every run' },
  { id: 'PREPARED', label: 'Waiting for you' },
  { id: 'CONFIRMED', label: 'Authorized' },
  { id: 'SUBMITTED', label: 'Submitted' },
  { id: 'FAILED', label: 'Failed' },
  { id: 'CANCELLED', label: 'Cancelled' },
]

function formatStamp(value: string | null) {
  if (!value) return 'just now'
  const date = new Date(value.replace(/\.\d+$/, ''))
  if (Number.isNaN(date.getTime())) return value
  return date.toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' })
}

function roleName(run: ApplicationRun) {
  return run.jobTitle || run.company || `Role #${run.trackedJobId}`
}

function shortHash(value: string) {
  return value.length > 12 ? `${value.slice(0, 12)}…` : value
}

function formatCost(micros: number | null | undefined) {
  if (micros == null) return 'unknown'
  const dollars = micros / 1_000_000
  if (dollars === 0) return '$0.00'
  if (dollars < 0.01) return `$${dollars.toFixed(4)}`
  return `$${dollars.toFixed(2)}`
}

function formatTokens(value: number) {
  return value.toLocaleString()
}

function matchesFilter(run: ApplicationRun, filter: AuditFilter) {
  return filter === 'ALL' || run.state === filter
}

function compositionSummary(packet: ApplicationPacket) {
  switch (packet.compositionStatus) {
    case 'COMPOSED':
      return `AI composed · ${packet.model ?? 'model'} · prompt ${packet.promptVersion ?? '—'} · ${packet.tokenCost ?? 0} tokens`
    case 'FALLBACK':
      return 'AI draft refused; the deterministic packet was kept'
    case 'DETERMINISTIC':
      return 'Deterministic packet; the AI composer was off'
    default:
      return 'Deterministic packet'
  }
}

function needsConfirmation(answer: ApplicationAnswer) {
  return answer.questionKind === 'SENSITIVE' || answer.questionKind === 'LEGAL_ATTESTATION'
}

/**
 * The read-only record behind the review gate.
 *
 * <p>This page never approves, skips, or edits a packet. It fetches the run
 * list, then one run's frozen packet and timeline on demand, so a long history
 * stays cheap to open. The hash shown here is the same hash the review screen
 * authorises; if it changes, a confirmation was recorded and the packet was
 * re-frozen.
 */
export default function DashboardAudit() {
  const [runs, setRuns] = useState<ApplicationRun[] | null>(null)
  const [tasks, setTasks] = useState<AutomationTask[]>([])
  const [costs, setCosts] = useState<AiUsageSummary | null>(null)
  const [loading, setLoading] = useState(true)
  const [refreshing, setRefreshing] = useState(false)
  const [note, setNote] = useState<Note | null>(null)
  const [filter, setFilter] = useState<AuditFilter>('ALL')
  const [drawerId, setDrawerId] = useState<number | null>(null)
  const [detail, setDetail] = useState<ApplicationRunDetail | null>(null)
  const [events, setEvents] = useState<ApplicationRunEvent[] | null>(null)
  const [detailLoading, setDetailLoading] = useState(false)
  const [detailError, setDetailError] = useState<string | null>(null)
  const detailRequest = useRef(0)

  const load = useCallback(async (quiet = false) => {
    if (quiet) setRefreshing(true)
    try {
      const [runResult, taskResult, costResult] = await Promise.allSettled([
        listApplications(),
        listAutomationTasks(),
        getApplicationCosts(),
      ])
      if (runResult.status === 'rejected') throw runResult.reason
      setRuns(runResult.value)
      setCosts(costResult.status === 'fulfilled' ? costResult.value : null)
      if (taskResult.status === 'fulfilled') {
        setTasks(taskResult.value)
        setNote(null)
      } else {
        setTasks([])
        setNote({
          tone: 'info',
          text: 'The run history loaded. The live queue could not be read, so browser state is omitted.',
        })
      }
    } catch (error) {
      setNote({
        tone: 'error',
        text: error instanceof Error ? error.message : 'Could not load your application history',
      })
    } finally {
      setLoading(false)
      setRefreshing(false)
    }
  }, [])

  useEffect(() => {
    void load()
  }, [load])

  // The history changes when a packet is confirmed or a browser reports an
  // outcome. Refresh quietly while the tab is visible, but never under a drawer.
  useEffect(() => {
    const timer = window.setInterval(() => {
      if (document.visibilityState === 'visible' && drawerId === null) {
        void load(true)
      }
    }, 30000)
    return () => window.clearInterval(timer)
  }, [drawerId, load])

  const openDrawer = useCallback(async (id: number) => {
    const request = ++detailRequest.current
    setDrawerId(id)
    setDetail(null)
    setEvents(null)
    setDetailError(null)
    setDetailLoading(true)
    try {
      const [runDetail, timeline] = await Promise.all([
        getApplication(id),
        getApplicationEvents(id),
      ])
      if (detailRequest.current !== request) return
      setDetail(runDetail)
      setEvents(timeline)
    } catch (error) {
      if (detailRequest.current !== request) return
      setDetailError(
        error instanceof Error ? error.message : 'Could not open that application'
      )
    } finally {
      if (detailRequest.current === request) setDetailLoading(false)
    }
  }, [])

  const closeDrawer = useCallback(() => {
    detailRequest.current += 1
    setDrawerId(null)
    setDetail(null)
    setEvents(null)
    setDetailError(null)
    setDetailLoading(false)
  }, [])

  const taskByRun = useMemo(() => {
    const map = new Map<number, AutomationTask>()
    for (const task of tasks) {
      if (task.runId !== null && !map.has(task.runId)) map.set(task.runId, task)
    }
    return map
  }, [tasks])

  const counts = useMemo(() => {
    const rows = runs ?? []
    return {
      ALL: rows.length,
      PREPARED: rows.filter((run) => run.state === 'PREPARED').length,
      CONFIRMED: rows.filter((run) => run.state === 'CONFIRMED').length,
      SUBMITTED: rows.filter((run) => run.state === 'SUBMITTED').length,
      FAILED: rows.filter((run) => run.state === 'FAILED').length,
      CANCELLED: rows.filter((run) => run.state === 'CANCELLED').length,
    }
  }, [runs])

  const visible = useMemo(() => {
    const rows = runs ?? []
    return rows.filter((run) => matchesFilter(run, filter))
  }, [runs, filter])

  return (
    <div className="page dashboard-page">
      <div className="page-head dashboard-head">
        <p className="eyebrow">Control room / Audit</p>
        <h1>Every packet, every decision, in one place.</h1>
        <p className="lede">
          A read-only record of what was frozen, how it was composed, what you confirmed, and what
          the browser reported. Approval and skipping stay on the Automation page; this history never
          changes a packet.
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
              <p className="meta">Reading the run history…</p>
            </div>
          ) : runs === null ? (
            <div className="empty">
              <h3>The history could not load.</h3>
              <p className="small">Check that the backend is running, then refresh this page.</p>
              <button className="btn sm" type="button" onClick={() => void load()}>
                Try again
              </button>
            </div>
          ) : (
            <>
              <section className="audit-metrics" aria-label="Run history summary">
                <article className="dash-metric">
                  <div className="dash-metric-top">
                    <span>All runs</span>
                    <strong className="tnum">{counts.ALL}</strong>
                  </div>
                  <p className="dash-metric-line">Every attempt, including retries and stopped runs.</p>
                </article>

                <article className={`dash-metric${counts.PREPARED > 0 ? ' is-attention' : ''}`}>
                  <div className="dash-metric-top">
                    <span>Waiting for you</span>
                    <strong className="tnum">{counts.PREPARED}</strong>
                  </div>
                  <p className="dash-metric-line">
                    {counts.PREPARED > 0
                      ? 'Frozen packets that cannot leave until you release them.'
                      : 'Nothing is blocked on a review.'}
                  </p>
                </article>

                <article className="dash-metric">
                  <div className="dash-metric-top">
                    <span>Authorized</span>
                    <strong className="tnum">{counts.CONFIRMED}</strong>
                  </div>
                  <p className="dash-metric-line">
                    Confirmed packets that have not reported an outcome yet.
                  </p>
                </article>

                <article className="dash-metric">
                  <div className="dash-metric-top">
                    <span>Submitted</span>
                    <strong className="tnum">{counts.SUBMITTED}</strong>
                  </div>
                  <p className="dash-metric-line">The browser reported the real form was sent.</p>
                </article>

                <article className="dash-metric">
                  <div className="dash-metric-top">
                    <span>Stopped</span>
                    <strong className="tnum">{counts.FAILED + counts.CANCELLED}</strong>
                  </div>
                  <p className="dash-metric-line">Failed or cancelled attempts, kept for the record.</p>
                </article>
              </section>

              <section className="settings-panel dash-queue">
                <header className="settings-head dash-queue-head">
                  <div>
                    <h2>Run history</h2>
                    <p className="meta">
                      Newest first. Each row is one frozen packet; a retry appears as another
                      attempt. Tasks skipped before a packet was prepared stay on the Automation
                      page.
                    </p>
                  </div>
                  <button
                    className="btn ghost sm"
                    type="button"
                    disabled={refreshing}
                    onClick={() => void load(true)}
                  >
                    {refreshing ? 'Refreshing…' : 'Refresh history'}
                  </button>
                </header>

                <div className="track-filters" role="group" aria-label="Filter the run history">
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

                {visible.length === 0 ? (
                  <div className="empty">
                    <h3>{runs.length === 0 ? 'No application history yet.' : 'Nothing in this view.'}</h3>
                    <p className="small">
                      {runs.length === 0
                        ? 'A run appears here when the agent freezes a packet for a role. Nothing is sent until you approve it.'
                        : 'Pick another state, or show every run. A run does not disappear because you changed the view.'}
                    </p>
                    <div className="row">
                      {runs.length === 0 ? (
                        <>
                          <Link className="btn sm" to="/sourcing">
                            Source fit-ready roles
                          </Link>
                          <Link className="btn ghost sm" to="/dashboard/automation">
                            Open automation
                          </Link>
                        </>
                      ) : (
                        <button className="btn sm" type="button" onClick={() => setFilter('ALL')}>
                          Show every run
                        </button>
                      )}
                    </div>
                  </div>
                ) : (
                  <div className="queue-list">
                    {visible.map((run) => {
                      const task = taskByRun.get(run.id)
                      return (
                        <article
                          className={`queue-row queue-${RUN_STATE_TONE[run.state]}`}
                          key={run.id}
                        >
                          <div className="queue-main">
                            <p className="meta">
                              {run.company || 'Unknown company'} · prepared{' '}
                              {formatStamp(run.createdAt)}
                            </p>
                            <h3>{roleName(run)}</h3>
                            <div className="queue-meta">
                              <span className={`queue-pill ${RUN_STATE_TONE[run.state]}`}>
                                {RUN_STATE_LABEL[run.state]}
                              </span>
                              <span className="tag">attempt {run.attempt + 1}</span>
                              <span className="tag" title={run.packetHash}>
                                hash {shortHash(run.packetHash)}
                              </span>
                              <span className="tag">run #{run.id}</span>
                              {task && (
                                <span className={`queue-pill ${TASK_STATE_TONE[task.state]}`}>
                                  browser: {TASK_STATE_LABEL[task.state]}
                                </span>
                              )}
                            </div>
                            <p className="queue-note">{RUN_STATE_NOTE[run.state]}</p>
                            {run.failureReason && <p className="queue-reason">{run.failureReason}</p>}
                            {task?.lastError && task.lastError !== run.failureReason && (
                              <p className="queue-reason">{task.lastError}</p>
                            )}
                          </div>
                          <div className="queue-side">
                            {run.jobUrl && (
                              <a
                                className="meta queue-link"
                                href={run.jobUrl}
                                target="_blank"
                                rel="noreferrer noopener"
                              >
                                Open posting
                              </a>
                            )}
                            <button
                              className="btn ghost sm"
                              type="button"
                              onClick={() => void openDrawer(run.id)}
                            >
                              Inspect history
                            </button>
                          </div>
                        </article>
                      )
                    })}
                  </div>
                )}
              </section>

              <section className="settings-panel audit-costs" aria-label="AI cost ledger">
                <header className="settings-head">
                  <div>
                    <h2>AI cost ledger</h2>
                    <p className="meta">
                      Every model attempt, with the token estimate recorded when it was made.
                      Unknown means the provider failed before a token count was available;
                      reconcile it with the provider bill.
                    </p>
                  </div>
                </header>

                {costs ? (
                  <>
                    <div className="audit-cost-summary">
                      <article>
                        <p className="meta">This month</p>
                        <strong className="tnum">
                          {formatCost(costs.thisMonth.estimatedCostMicros)}
                        </strong>
                        <p className="small">
                          {costs.thisMonth.attempts} attempt
                          {costs.thisMonth.attempts === 1 ? '' : 's'} ·{' '}
                          {formatTokens(costs.thisMonth.knownTokens)} tokens
                          {costs.thisMonth.unknownAttempts > 0 &&
                            ` · ${costs.thisMonth.unknownAttempts} unknown`}
                        </p>
                      </article>

                      <article>
                        <p className="meta">All time</p>
                        <strong className="tnum">
                          {formatCost(costs.allTime.estimatedCostMicros)}
                        </strong>
                        <p className="small">
                          {costs.allTime.attempts} attempt
                          {costs.allTime.attempts === 1 ? '' : 's'} ·{' '}
                          {formatTokens(costs.allTime.knownTokens)} tokens
                          {costs.allTime.unknownAttempts > 0 &&
                            ` · ${costs.allTime.unknownAttempts} unknown`}
                        </p>
                      </article>

                      <article>
                        <p className="meta">Composed / fallback</p>
                        <strong className="tnum">
                          {costs.allTime.composed} / {costs.allTime.fallbacks}
                        </strong>
                        <p className="small">
                          A fallback still spent the tokens it used; the packet stayed deterministic.
                        </p>
                      </article>
                    </div>

                    {costs.recent.length > 0 ? (
                      <ul className="audit-cost-list">
                        {costs.recent.map((event) => (
                          <AiCostRow key={event.id} event={event} onInspect={openDrawer} />
                        ))}
                      </ul>
                    ) : (
                      <p className="meta">
                        No model attempts yet. The ledger fills when a packet is composed.
                      </p>
                    )}
                  </>
                ) : (
                  <p className="meta">
                    The AI cost summary could not be read. The run history above is unaffected.
                  </p>
                )}
              </section>

              <p className="meta audit-note">
                This page is read-only. To approve or skip a waiting packet, use{' '}
                <Link to="/dashboard/automation">Automation</Link>.
              </p>
            </>
          )}
        </div>
      </div>

      {drawerId !== null && (
        <AuditDrawer
          detail={detail}
          events={events}
          task={taskByRun.get(drawerId) ?? null}
          loading={detailLoading}
          error={detailError}
          onClose={closeDrawer}
        />
      )}
    </div>
  )
}

interface AiCostRowProps {
  event: AiUsageEvent
  onInspect: (id: number) => void
}

function AiCostRow({ event, onInspect }: AiCostRowProps) {
  return (
    <li className="audit-cost-row">
      <span className={`queue-pill ${event.status === 'COMPOSED' ? 'queued' : 'blocked'}`}>
        {event.status === 'COMPOSED' ? 'composed' : 'fallback'}
      </span>
      <span className="meta">
        {event.model ?? '—'} · prompt {event.promptVersion ?? '—'}
      </span>
      <span className="tag">
        {event.tokenCount == null ? 'tokens unknown' : `${formatTokens(event.tokenCount)} tokens`}
      </span>
      <span className="tag">{formatCost(event.estimatedCostMicros)}</span>
      <span className="meta">{formatStamp(event.createdAt)}</span>
      {event.runId !== null ? (
        <button className="link-btn" type="button" onClick={() => onInspect(event.runId!)}>
          Inspect run
        </button>
      ) : (
        <span className="meta">run deleted</span>
      )}
      {event.reason && <span className="audit-cost-reason">{event.reason}</span>}
    </li>
  )
}

interface AuditDrawerProps {
  detail: ApplicationRunDetail | null
  events: ApplicationRunEvent[] | null
  task: AutomationTask | null
  loading: boolean
  error: string | null
  onClose: () => void
}

function AuditDrawer({ detail, events, task, loading, error, onClose }: AuditDrawerProps) {
  const panel = useRef<HTMLElement>(null)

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

  const run = detail?.run
  const packet = detail?.packet
  const answers = packet?.answers ?? []
  const changes = packet?.changes ?? []
  const flags = packet?.flags ?? []
  const violations = packet?.validationViolations ?? []
  const reviewAnswers = answers.filter(needsConfirmation)
  const confirmedAnswers = reviewAnswers.filter((answer) => Boolean(answer.explicitlyConfirmed))
  const draftedAnswers = answers.filter((answer) => answer.answer?.trim()).length
  const blankAnswers = answers.length - draftedAnswers
  const sensitiveCount = answers.filter((answer) => answer.questionKind === 'SENSITIVE').length
  const legalCount = answers.filter((answer) => answer.questionKind === 'LEGAL_ATTESTATION').length

  return (
    <div
      className="drawer-backdrop"
      role="presentation"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) onClose()
      }}
    >
      <aside
        className="packet-drawer audit-drawer"
        role="dialog"
        aria-modal="true"
        aria-labelledby="audit-title"
        tabIndex={-1}
        ref={panel}
      >
        <header className="packet-head">
          <div>
            <p className="eyebrow">Run history</p>
            <h2 id="audit-title">{run ? roleName(run) : 'Opening the record…'}</h2>
            <p className="meta">
              {run?.company || 'Unknown company'}
              {run ? ` · run #${run.id} · hash ${shortHash(run.packetHash)}` : ''}
            </p>
          </div>
          <button className="btn ghost sm" type="button" onClick={onClose}>
            Close
          </button>
        </header>

        {loading && <p className="meta">Reading the packet and its timeline…</p>}
        {error && (
          <p className="status error" role="alert">
            <span>{error}</span>
          </p>
        )}

        {detail && run && packet && (
          <>
            <div className="packet-status">
              <span className={`queue-pill ${RUN_STATE_TONE[run.state]}`}>
                {RUN_STATE_LABEL[run.state]}
              </span>
              <span className="meta">{RUN_STATE_NOTE[run.state]}</span>
            </div>

            {task && (
              <div className="packet-status">
                <span className={`queue-pill ${TASK_STATE_TONE[task.state]}`}>
                  Browser: {TASK_STATE_LABEL[task.state]}
                </span>
                <span className="meta">
                  {task.attempts > 0 ? `${task.attempts} claim(s). ` : ''}
                  {task.lastError ?? 'The browser has not reported an error.'}
                </span>
              </div>
            )}

            <section className="packet-block">
              <div className="packet-block-head">
                <h3>The frozen packet</h3>
                <span className="meta">the hash identifies these exact bytes</span>
              </div>
              <dl className="kv">
                <div>
                  <dt>Packet hash</dt>
                  <dd>
                    <code className="audit-hash">{run.packetHash}</code>
                  </dd>
                </div>
                <div>
                  <dt>Resume</dt>
                  <dd>
                    {packet.resumeName} · {packet.resumeContent.length.toLocaleString()} characters
                  </dd>
                </div>
                <div>
                  <dt>Resume hash</dt>
                  <dd>
                    <code className="audit-hash">{packet.resumeHash}</code>
                  </dd>
                </div>
                <div>
                  <dt>Channel</dt>
                  <dd>{run.channel.toLowerCase()}</dd>
                </div>
                <div>
                  <dt>Prepared</dt>
                  <dd>{formatStamp(run.createdAt)}</dd>
                </div>
                <div>
                  <dt>Confirmed</dt>
                  <dd>{run.confirmedAt ? formatStamp(run.confirmedAt) : 'Not yet'}</dd>
                </div>
                <div>
                  <dt>Submitted</dt>
                  <dd>{run.submittedAt ? formatStamp(run.submittedAt) : 'Not yet'}</dd>
                </div>
                {run.failureReason && (
                  <div>
                    <dt>Failure</dt>
                    <dd>{run.failureReason}</dd>
                  </div>
                )}
              </dl>
            </section>

            <section className="packet-block">
              <div className="packet-block-head">
                <h3>How this packet was made</h3>
                <span className="meta">{compositionSummary(packet)}</span>
              </div>
              <dl className="kv">
                <div>
                  <dt>Composition</dt>
                  <dd>{packet.compositionStatus ?? 'DETERMINISTIC'}</dd>
                </div>
                <div>
                  <dt>Model</dt>
                  <dd>{packet.model ?? '—'}</dd>
                </div>
                <div>
                  <dt>Prompt</dt>
                  <dd>{packet.promptVersion ?? '—'}</dd>
                </div>
                <div>
                  <dt>Composer</dt>
                  <dd>{packet.composerVersion ?? '—'}</dd>
                </div>
                <div>
                  <dt>Token cost</dt>
                  <dd>
                    {packet.tokenCost ?? (packet.compositionStatus === 'FALLBACK' ? 'unknown' : 0)}
                  </dd>
                </div>
                <div>
                  <dt>Composed</dt>
                  <dd>{packet.composedAt ? formatStamp(packet.composedAt) : '—'}</dd>
                </div>
              </dl>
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

            <section className="packet-block">
              <div className="packet-block-head">
                <h3>Answers and confirmations</h3>
                <span className="meta">
                  {answers.length} answer{answers.length === 1 ? '' : 's'} in the packet
                </span>
              </div>
              <dl className="kv">
                <div>
                  <dt>Drafted</dt>
                  <dd>
                    {draftedAnswers} drafted · {blankAnswers} left for you
                  </dd>
                </div>
                <div>
                  <dt>Sensitive or legal</dt>
                  <dd>
                    {sensitiveCount} sensitive · {legalCount} legal · {confirmedAnswers.length} of{' '}
                    {reviewAnswers.length} confirmed
                  </dd>
                </div>
              </dl>
              {reviewAnswers.length > 0 && (
                <ul className="audit-confirmations">
                  {reviewAnswers.map((answer, index) => (
                    <li key={`${answer.question}-${index}`}>
                      <span
                        className={`queue-pill ${
                          answer.explicitlyConfirmed ? 'claimed' : 'review'
                        }`}
                      >
                        {answer.explicitlyConfirmed ? 'confirmed' : 'awaiting you'}
                      </span>
                      <span>{answer.question}</span>
                      <span className="meta">
                        {answer.questionKind?.replaceAll('_', ' ').toLowerCase()}
                      </span>
                    </li>
                  ))}
                </ul>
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
                        <span className="packet-flag">
                          {change.kind.replaceAll('_', ' ').toLowerCase()}
                        </span>
                        <span className="meta">
                          {Math.round(change.confidence * 100)}% confidence
                        </span>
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
                <h3>Timeline</h3>
                <span className="meta">oldest first</span>
              </div>
              {events === null ? (
                <p className="meta">Loading the timeline…</p>
              ) : events.length === 0 ? (
                <p className="meta">No timeline events were recorded.</p>
              ) : (
                <ol className="audit-events">
                  {events.map((event, index) => (
                    <li className="audit-event" key={`${event.kind}-${event.at}-${index}`}>
                      <div className="audit-event-head">
                        <span className={`queue-pill ${EVENT_TONE[event.kind] ?? 'skipped'}`}>
                          {EVENT_LABEL[event.kind] ?? event.kind.replaceAll('_', ' ').toLowerCase()}
                        </span>
                        <span className="meta">{formatStamp(event.at)}</span>
                      </div>
                      <p className="meta">
                        {event.fromState && event.fromState !== event.toState
                          ? `${RUN_STATE_LABEL[event.fromState]} → ${RUN_STATE_LABEL[event.toState]}`
                          : `State: ${RUN_STATE_LABEL[event.toState]}`}
                      </p>
                      {event.detail && <p className="audit-event-detail">{event.detail}</p>}
                    </li>
                  ))}
                </ol>
              )}
            </section>

            <section className="packet-block">
              <div className="packet-block-head">
                <h3>Packet contents</h3>
                <span className="meta">the exact text frozen for this run</span>
              </div>
              <details className="audit-details">
                <summary>Cover letter</summary>
                <pre className="packet-text">
                  {packet.coverLetter?.trim() || 'No cover letter is attached to this packet.'}
                </pre>
              </details>
              <details className="audit-details">
                <summary>Resume to send</summary>
                <pre className="packet-text">{packet.resumeContent}</pre>
              </details>
            </section>

            <footer className="packet-actions">
              <Link className="btn ghost" to="/dashboard/automation" onClick={onClose}>
                Open the review gate
              </Link>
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
