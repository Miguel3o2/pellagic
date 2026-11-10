import { useEffect, useMemo, useState } from 'react'
import type { FormEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import {
  deleteTrackedJob,
  getTrackedJob,
  listTrackedJobs,
  saveTrackedJob,
  updateTrackedJob,
  type TrackerStatus,
  type TrackedJob,
} from '../lib/api'
import { savePendingJob } from '../lib/evaluate'

const STATUS_ORDER: TrackerStatus[] = [
  'SAVED',
  'APPLIED',
  'INTERVIEWING',
  'OFFER',
  'REJECTED',
  'ARCHIVED',
]

const STATUS_LABEL: Record<TrackerStatus, string> = {
  SAVED: 'Saved',
  APPLIED: 'Applied',
  INTERVIEWING: 'Interviewing',
  OFFER: 'Offer',
  REJECTED: 'Rejected',
  ARCHIVED: 'Archived',
}

const VERDICT_LABEL: Record<string, string> = {
  strong: 'Strong',
  good: 'Good',
  fair: 'Fair',
  weak: 'Weak',
}

const SOURCE_LABEL: Record<string, string> = {
  LIBRARY: 'Role library',
  PASTED: 'Pasted',
  EVALUATION: 'Evaluation',
  SOURCED: 'ATS feed',
  LINKEDIN: 'LinkedIn',
  INDEED: 'Indeed',
  GLASSDOOR: 'Glassdoor',
  JOBSTREET: 'JobStreet',
  IMPORTED: 'Imported',
  CAPTURED: 'Captured',
  OTHER: 'Other',
}

function sourceLabel(value: string | null) {
  if (!value) return null
  return SOURCE_LABEL[value] ?? value
}

type TrackerView = 'list' | 'board'

const PIPELINE_NOTE: Record<TrackerStatus, string> = {
  SAVED: 'You are interested but have not applied.',
  APPLIED: 'An application is out.',
  INTERVIEWING: 'In the process — screens, loops, take-homes.',
  OFFER: 'An offer is on the table.',
  REJECTED: 'Closed by them.',
  ARCHIVED: 'Done with it, either way. Kept for the history.',
}

type Status = { kind: 'error' | 'ok' | 'info'; text: string }

const EMPTY_DRAFT = { title: '', company: '', location: '', url: '', description: '' }

function hostOf(url: string | null) {
  if (!url) return null
  try {
    return new URL(url).host.replace(/^www\./, '')
  } catch {
    return null
  }
}

function whenLabel(value: string | null) {
  if (!value) return null
  // A posted date arrives as a date, not a timestamp. Parsing "2026-11-08"
  // directly treats it as UTC midnight, which can show the previous day in
  // western time zones. Build it as a local date instead.
  const dateOnly = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value)
  const date = dateOnly
    ? new Date(Number(dateOnly[1]), Number(dateOnly[2]) - 1, Number(dateOnly[3]))
    : new Date(value)
  if (Number.isNaN(date.getTime())) return null
  return date.toLocaleDateString(undefined, { month: 'short', day: 'numeric' })
}

/** Whole days since a timestamp, or null when it cannot be read. */
function daysSince(value: string | null) {
  if (!value) return null
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return null
  return Math.max(0, Math.floor((Date.now() - date.getTime()) / 86_400_000))
}

function appliedLabel(value: string | null) {
  const day = whenLabel(value)
  if (!day) return null
  const days = daysSince(value)
  if (days === null) return `Applied ${day}`
  if (days === 0) return 'Applied today'
  if (days === 1) return 'Applied yesterday'
  return `Applied ${day} · ${days}d`
}

/**
 * The tracker: roles a person is pursuing, the report behind each one, and
 * where it stands. Unlike the workspace's report — which lives in the tab it
 * was made in — everything here is stored against the account, so it is still
 * there tomorrow.
 */
export default function Tracker() {
  const navigate = useNavigate()

  const [rows, setRows] = useState<TrackedJob[] | null>(null)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [filter, setFilter] = useState<'ALL' | TrackerStatus>('ALL')
  const [query, setQuery] = useState('')
  const [sourceFilter, setSourceFilter] = useState('ALL')
  const [easyOnly, setEasyOnly] = useState(false)
  const [view, setView] = useState<TrackerView>('list')
  const [busyId, setBusyId] = useState<number | null>(null)
  const [confirmId, setConfirmId] = useState<number | null>(null)
  const [editingNoteId, setEditingNoteId] = useState<number | null>(null)
  const [notesDraft, setNotesDraft] = useState<Record<number, string>>({})
  const [status, setStatus] = useState<Status | null>(null)

  const [showForm, setShowForm] = useState(false)
  const [draft, setDraft] = useState(EMPTY_DRAFT)

  useEffect(() => {
    let active = true
    listTrackedJobs()
      .then((loaded) => {
        if (active) setRows(loaded)
      })
      .catch((error: unknown) => {
        if (!active) return
        setLoadError((error as Error).message)
        setRows([])
      })
    return () => {
      active = false
    }
  }, [])

  const counts = useMemo(() => {
    const tally: Record<string, number> = { ALL: 0 }
    for (const value of STATUS_ORDER) tally[value] = 0
    for (const row of rows ?? []) {
      tally.ALL += 1
      tally[row.status] = (tally[row.status] ?? 0) + 1
    }
    return tally
  }, [rows])

  const sources = useMemo(
    () =>
      Array.from(
        new Set(
          (rows ?? [])
            .map((row) => row.source)
            .filter((value): value is string => Boolean(value))
        )
      ).sort(),
    [rows]
  )

  const needle = query.trim().toLowerCase()
  const matchesQuery = useMemo(
    () => (row: TrackedJob) =>
      (!needle ||
        [row.jobTitle, row.company, row.location, row.notes]
          .filter(Boolean)
          .join(' ')
          .toLowerCase()
          .includes(needle)) &&
      (sourceFilter === 'ALL' || row.source === sourceFilter) &&
      (!easyOnly || row.easyApply),
    [needle, sourceFilter, easyOnly]
  )

  const visible = useMemo(
    () =>
      (rows ?? []).filter(
        (row) => (filter === 'ALL' || row.status === filter) && matchesQuery(row)
      ),
    [rows, filter, matchesQuery]
  )

  const boardRows = useMemo(() => (rows ?? []).filter(matchesQuery), [rows, matchesQuery])

  function replaceRow(updated: TrackedJob) {
    setRows((current) => (current ?? []).map((item) => (item.id === updated.id ? updated : item)))
  }

  async function changeStatus(row: TrackedJob, next: TrackerStatus) {
    if (next === row.status) return
    setBusyId(row.id)
    setStatus(null)
    try {
      replaceRow(await updateTrackedJob(row.id, { status: next }))
    } catch (error) {
      setStatus({ kind: 'error', text: (error as Error).message })
    } finally {
      setBusyId(null)
    }
  }

  async function saveNote(row: TrackedJob) {
    const draftNote = notesDraft[row.id]
    if (draftNote === undefined || draftNote === (row.notes ?? '')) {
      setEditingNoteId(null)
      return
    }
    setBusyId(row.id)
    setStatus(null)
    try {
      replaceRow(await updateTrackedJob(row.id, { status: row.status, notes: draftNote }))
      setNotesDraft((current) => {
        const next = { ...current }
        delete next[row.id]
        return next
      })
      setEditingNoteId(null)
      setStatus({ kind: 'ok', text: 'Note saved.' })
    } catch (error) {
      setStatus({ kind: 'error', text: (error as Error).message })
    } finally {
      setBusyId(null)
    }
  }

  async function remove(row: TrackedJob) {
    setBusyId(row.id)
    setStatus(null)
    try {
      await deleteTrackedJob(row.id)
      setRows((current) => (current ?? []).filter((item) => item.id !== row.id))
      setConfirmId(null)
      setStatus({
        kind: 'info',
        text: `Removed ${row.jobTitle ?? row.company ?? 'that role'} from the tracker.`,
      })
    } catch (error) {
      setStatus({ kind: 'error', text: (error as Error).message })
    } finally {
      setBusyId(null)
    }
  }

  /**
   * Hands the saved posting to the workspace. The description only lives on the
   * detail response, so it is fetched first rather than left blank.
   */
  async function scoreIt(row: TrackedJob) {
    setBusyId(row.id)
    setStatus(null)
    try {
      const detail = await getTrackedJob(row.id)
      savePendingJob({
        id: `tracked-${row.id}`,
        title: detail.job.jobTitle ?? 'Saved role',
        company: detail.job.company ?? '',
        location: detail.job.location ?? '',
        type: 'Full-time',
        seniority: '',
        domain: '',
        posted: '',
        salary: '',
        description: detail.jobDescription ?? '',
      })
      navigate('/evaluate')
    } catch (error) {
      setStatus({ kind: 'error', text: (error as Error).message })
      setBusyId(null)
    }
  }

  async function addRole(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!draft.title.trim() && !draft.company.trim()) {
      setStatus({ kind: 'error', text: 'A role needs at least a title or a company.' })
      return
    }
    setBusyId(-1)
    setStatus(null)
    try {
      const created = await saveTrackedJob({
        jobTitle: draft.title.trim() || undefined,
        company: draft.company.trim() || undefined,
        location: draft.location.trim() || undefined,
        jobUrl: draft.url.trim() || undefined,
        jobDescription: draft.description.trim() || undefined,
        source: 'PASTED',
      })
      setRows((current) => [created, ...(current ?? []).filter((item) => item.id !== created.id)])
      setDraft(EMPTY_DRAFT)
      setShowForm(false)
      setStatus({
        kind: 'ok',
        text: `Saved ${created.jobTitle ?? created.company}. Score it whenever you are ready — the evaluation will attach to this role.`,
      })
    } catch (error) {
      setStatus({ kind: 'error', text: (error as Error).message })
    } finally {
      setBusyId(null)
    }
  }

  return (
    <div className="page">
      <div className="page-head">
        <p className="eyebrow">Tracker</p>
        <h1>Your job tracker.</h1>
        <p className="lede">
          Search jobs, save the ones you want, and move each role from saved to applied, interviewing,
          offer, or closed. The report stays attached, so you can see the fit you started with at every
          step.
        </p>
        <div className="row jobs-head-actions">
          <Link className="btn" to="/jobs">
            Search jobs
          </Link>
          <Link className="btn ghost" to="/evaluate">
            Score a posting
          </Link>
        </div>
      </div>

      <div className="stat-row four tracker-stats">
        <div className="stat-card">
          <b>{rows ? rows.length : '—'}</b>
          <span>Tracked roles</span>
        </div>
        <div className="stat-card">
          <b>{rows ? counts.APPLIED : '—'}</b>
          <span>Applied</span>
        </div>
        <div className="stat-card">
          <b>{rows ? counts.INTERVIEWING : '—'}</b>
          <span>Interviewing</span>
        </div>
        <div className="stat-card">
          <b>{rows ? counts.OFFER : '—'}</b>
          <span>Offers</span>
        </div>
      </div>

      {status && (
        <div
          className={`status ${status.kind}`}
          role={status.kind === 'error' ? 'alert' : 'status'}
          style={{ marginBottom: '1rem' }}
        >
          <span>{status.text}</span>
          <button className="status-close" onClick={() => setStatus(null)} aria-label="Dismiss">
            ×
          </button>
        </div>
      )}

      {loadError && !status && (
        <div className="status error" role="alert" style={{ marginBottom: '1rem' }}>
          <span>{loadError}</span>
        </div>
      )}

      <div className="row tracker-actions-row">
        <button onClick={() => setShowForm((open) => !open)} className="btn ghost">
          {showForm ? 'Close' : 'Add a role you found elsewhere'}
        </button>
        <Link className="btn quiet" to="/role-library">
          Browse the role library
        </Link>
      </div>

      {showForm && (
        <form className="panel" onSubmit={addRole}>
          <div className="panel-head">
            <h3>Save a role without scoring it</h3>
            <span className="meta">Only a title or a company is required</span>
          </div>

          <div className="grid-2 mb-1">
            <label className="field">
              <span>Job title</span>
              <input
                value={draft.title}
                onChange={(event) => setDraft({ ...draft, title: event.target.value })}
                placeholder="Staff Machine Learning Engineer"
              />
            </label>
            <label className="field">
              <span>Company</span>
              <input
                value={draft.company}
                onChange={(event) => setDraft({ ...draft, company: event.target.value })}
                placeholder="Atlas Search"
              />
            </label>
          </div>

          <div className="grid-2 mb-1">
            <label className="field">
              <span>Location</span>
              <input
                value={draft.location}
                onChange={(event) => setDraft({ ...draft, location: event.target.value })}
                placeholder="Remote · EU"
              />
            </label>
            <label className="field">
              <span>Link</span>
              <input
                value={draft.url}
                onChange={(event) => setDraft({ ...draft, url: event.target.value })}
                placeholder="https://…"
              />
            </label>
          </div>

          <label className="field tight mb-1">
            <span>Posting text</span>
            <textarea
              value={draft.description}
              onChange={(event) => setDraft({ ...draft, description: event.target.value })}
              placeholder="Paste the description so the role can be scored later without hunting for it again."
            />
            <span className="field-hint">
              Optional. With the text saved, “Score this posting” opens the workspace already filled in.
            </span>
          </label>

          <div className="panel-actions">
            <button className="btn" type="submit" disabled={busyId === -1}>
              {busyId === -1 ? 'Saving…' : 'Save to tracker'}
            </button>
            <button
              className="btn ghost"
              type="button"
              onClick={() => {
                setDraft(EMPTY_DRAFT)
                setShowForm(false)
              }}
            >
              Cancel
            </button>
          </div>
        </form>
      )}

      <div className="tracker-toolbar">
        <label className="field tracker-search">
          <span>Search your tracker</span>
          <input
            type="search"
            value={query}
            placeholder="Title, company, location, or note"
            onChange={(event) => setQuery(event.target.value)}
          />
        </label>
        <div className="segmented tracker-view" role="group" aria-label="Tracker view">
          <button
            type="button"
            className={`seg${view === 'list' ? ' on' : ''}`}
            aria-pressed={view === 'list'}
            onClick={() => setView('list')}
          >
            List
          </button>
          <button
            type="button"
            className={`seg${view === 'board' ? ' on' : ''}`}
            aria-pressed={view === 'board'}
            onClick={() => {
              setView('board')
              setFilter('ALL')
            }}
          >
            Board
          </button>
        </div>
      </div>

      <div className="tracker-source-filters">
        <label className="field tracker-source">
          <span>Source</span>
          <select value={sourceFilter} onChange={(event) => setSourceFilter(event.target.value)}>
            <option value="ALL">All sources</option>
            {sources.map((source) => (
              <option key={source} value={source}>
                {sourceLabel(source)}
              </option>
            ))}
          </select>
        </label>
        <label className="sourcing-check tracker-easy-filter">
          <input
            type="checkbox"
            checked={easyOnly}
            onChange={(event) => setEasyOnly(event.target.checked)}
          />
          <span>Easy apply only</span>
        </label>
        {(sourceFilter !== 'ALL' || easyOnly) && (
          <button
            type="button"
            className="btn quiet sm"
            onClick={() => {
              setSourceFilter('ALL')
              setEasyOnly(false)
            }}
          >
            Clear source filters
          </button>
        )}
        <Link className="btn ghost sm tracker-import-link" to="/jobs/import">
          Import a list
        </Link>
      </div>

      {view === 'list' && (
        <div className="track-filters">
          <button
            type="button"
            className={`pill${filter === 'ALL' ? ' on' : ''}`}
            onClick={() => setFilter('ALL')}
          >
            All <span className="n">{counts.ALL}</span>
          </button>
          {STATUS_ORDER.map((value) => (
            <button
              key={value}
              type="button"
              className={`pill ${value.toLowerCase()}${filter === value ? ' on' : ''}`}
              onClick={() => setFilter(value)}
            >
              {STATUS_LABEL[value]} <span className="n">{counts[value]}</span>
            </button>
          ))}
        </div>
      )}

      {rows === null ? (
        <p className="meta">Loading your tracker…</p>
      ) : view === 'board' ? (
        <div className="tracker-board">
          {STATUS_ORDER.map((status) => {
            const column = boardRows.filter((row) => row.status === status)
            return (
              <section className="tracker-column" key={status}>
                <header className="tracker-column-head">
                  <span className={`pill ${status.toLowerCase()}`}>{STATUS_LABEL[status]}</span>
                  <span className="n">{column.length}</span>
                </header>
                {column.length === 0 ? (
                  <p className="meta tracker-column-empty">No roles here.</p>
                ) : (
                  column.map((row) => {
                    const applied = appliedLabel(row.appliedAt)
                    return (
                      <article className="tracker-card" key={row.id}>
                        <p className="meta">
                          {[row.company ?? 'Unknown company', row.location]
                            .filter(Boolean)
                            .join(' · ')}
                        </p>
                        <h3>{row.jobTitle ?? row.company ?? 'Untitled role'}</h3>
                        <div className="track-meta">
                          {row.overall !== null ? (
                            <>
                              <span className={`score ${row.verdict ?? ''}`}>{row.overall}</span>
                              <span className="tag">
                                {VERDICT_LABEL[row.verdict ?? ''] ?? row.verdict} fit
                              </span>
                            </>
                          ) : (
                            <span className="tag">not scored yet</span>
                          )}
                          {applied && <span className="tag">{applied}</span>}
                          {sourceLabel(row.source) && (
                            <span className="tag">{sourceLabel(row.source)}</span>
                          )}
                          {row.easyApply && <span className="pill easy">Easy apply</span>}
                        </div>
                        {row.notes && <p className="tracker-card-note">{row.notes}</p>}
                        <div className="tracker-card-actions">
                          <select
                            value={row.status}
                            disabled={busyId === row.id}
                            aria-label={`Status for ${row.jobTitle ?? row.company ?? 'role'}`}
                            onChange={(event) =>
                              void changeStatus(row, event.target.value as TrackerStatus)
                            }
                          >
                            {STATUS_ORDER.map((value) => (
                              <option key={value} value={value}>
                                {STATUS_LABEL[value]}
                              </option>
                            ))}
                          </select>
                          {row.hasReport ? (
                            <Link className="btn ghost sm" to={`/report?id=${row.id}`}>
                              Report
                            </Link>
                          ) : (
                            <button
                              className="btn ghost sm"
                              type="button"
                              disabled={busyId === row.id}
                              onClick={() => void scoreIt(row)}
                            >
                              Score
                            </button>
                          )}
                        </div>
                      </article>
                    )
                  })
                )}
              </section>
            )
          })}
        </div>
      ) : visible.length === 0 ? (
        <div className="empty">
          <h3>
            {rows.length === 0
              ? 'Nothing tracked yet.'
              : query.trim()
                ? 'No tracked roles match that search.'
                : 'Nothing in that column.'}
          </h3>
          <p className="small">
            {rows.length === 0
              ? 'Search live jobs, paste a role in from elsewhere, or run an evaluation and press “Save to tracker” on the report.'
              : query.trim()
                ? 'Try a shorter search, or clear the search box.'
                : 'Pick a different status, or show everything.'}
          </p>
          <div className="row">
            <Link className="btn sm" to="/jobs">
              Search jobs
            </Link>
            <Link className="btn ghost sm" to="/evaluate">
              Open the workspace
            </Link>
          </div>
        </div>
      ) : (
        <div className="track-list">
          {visible.map((row) => {
            const host = hostOf(row.jobUrl)
            const when = whenLabel(row.updatedAt)
            const applied = appliedLabel(row.appliedAt)
            const source = sourceLabel(row.source)
            const posted = whenLabel(row.postedAt)
            const rest = [row.company ?? 'Unknown company', row.location, when ? `updated ${when}` : null]
              .filter(Boolean)
              .join(' · ')

            return (
              <div className="track" key={row.id}>
                <div className="track-main">
                  <p className="meta">{rest}</p>
                  <h3>{row.jobTitle ?? row.company ?? 'Untitled role'}</h3>

                  <div className="track-meta">
                    <span className={`pill ${row.status.toLowerCase()}`}>{STATUS_LABEL[row.status]}</span>
                    {row.overall !== null ? (
                      <>
                        <span className={`score ${row.verdict ?? ''}`}>{row.overall}</span>
                        <span className="tag">
                          {VERDICT_LABEL[row.verdict ?? ''] ?? row.verdict} fit
                        </span>
                      </>
                    ) : (
                      <span className="tag">not scored yet</span>
                    )}
                    {row.hasReport && row.resumeName && (
                      <span className="tag">resume {row.resumeName}</span>
                    )}
                    {applied && <span className="tag">{applied}</span>}
                    {source && <span className="tag">{source}</span>}
                    {row.easyApply && <span className="pill easy">Easy apply</span>}
                    {posted && <span className="tag">Posted {posted}</span>}
                  </div>

                  {host && (
                    <p className="meta">
                      <a href={row.jobUrl ?? '#'} target="_blank" rel="noreferrer noopener">
                        {host}
                      </a>
                    </p>
                  )}

                  {editingNoteId === row.id ? (
                    <div className="track-note">
                      <label className="field tight">
                        <span>Note</span>
                        <textarea
                          rows={3}
                          autoFocus
                          value={notesDraft[row.id] ?? row.notes ?? ''}
                          onChange={(event) =>
                            setNotesDraft((current) => ({ ...current, [row.id]: event.target.value }))
                          }
                          placeholder="Who you spoke to, what the next step is, a date to follow up."
                        />
                      </label>
                      <div className="row">
                        <button
                          className="btn sm"
                          type="button"
                          disabled={busyId === row.id}
                          onClick={() => void saveNote(row)}
                        >
                          Save note
                        </button>
                        <button
                          className="btn ghost sm"
                          type="button"
                          onClick={() => {
                            setEditingNoteId(null)
                            setNotesDraft((current) => {
                              const next = { ...current }
                              delete next[row.id]
                              return next
                            })
                          }}
                        >
                          Cancel
                        </button>
                      </div>
                    </div>
                  ) : (
                    <p className="track-note-text">
                      {row.notes ? row.notes : <span className="meta">No note yet.</span>}{' '}
                      <button
                        className="link-btn"
                        type="button"
                        onClick={() => setEditingNoteId(row.id)}
                      >
                        {row.notes ? 'Edit note' : 'Add a note'}
                      </button>
                    </p>
                  )}
                </div>

                <div className="track-side">
                  <label className="field tight track-status">
                    <span>Status</span>
                    <select
                      value={row.status}
                      disabled={busyId === row.id}
                      onChange={(event) => void changeStatus(row, event.target.value as TrackerStatus)}
                    >
                      {STATUS_ORDER.map((value) => (
                        <option key={value} value={value}>
                          {STATUS_LABEL[value]}
                        </option>
                      ))}
                    </select>
                  </label>

                  <div className="track-actions">
                    {row.hasReport ? (
                      <Link className="btn ghost sm" to={`/report?id=${row.id}`}>
                        Open report
                      </Link>
                    ) : (
                      <button
                        className="btn ghost sm"
                        type="button"
                        disabled={busyId === row.id}
                        onClick={() => void scoreIt(row)}
                      >
                        Score this posting
                      </button>
                    )}

                    {confirmId === row.id ? (
                      <>
                        <button
                          className="btn danger sm"
                          type="button"
                          disabled={busyId === row.id}
                          onClick={() => void remove(row)}
                        >
                          Remove
                        </button>
                        <button
                          className="btn ghost sm"
                          type="button"
                          onClick={() => setConfirmId(null)}
                        >
                          Keep
                        </button>
                      </>
                    ) : (
                      <button
                        className="btn quiet sm"
                        type="button"
                        onClick={() => setConfirmId(row.id)}
                      >
                        Remove
                      </button>
                    )}
                  </div>
                </div>
              </div>
            )
          })}
        </div>
      )}

      <section className="legend pipeline">
        <p className="meta mb-1">What the columns mean</p>
        <ul>
          {STATUS_ORDER.map((value) => (
            <li key={value}>
              <span className={`pill ${value.toLowerCase()}`}>{STATUS_LABEL[value]}</span>
              <span className="small muted">{PIPELINE_NOTE[value]}</span>
            </li>
          ))}
        </ul>
        <p className="meta">
          The score is the same figure the report shows — the weighted blend of five axes, computed
          against your resume at the moment you ran it. Moving a role along the pipeline never changes it.
        </p>
      </section>
    </div>
  )
}
