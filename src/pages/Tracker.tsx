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
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return null
  return date.toLocaleDateString(undefined, { month: 'short', day: 'numeric' })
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

  const visible = useMemo(
    () => (rows ?? []).filter((row) => filter === 'ALL' || row.status === filter),
    [rows, filter]
  )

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
        <h1>Your applications, in one place.</h1>
        <p className="lede">
          Every role you save is kept against your account rather than in the tab you scored it in, so
          the report is still here tomorrow. A saved posting can carry its evaluation, and moves along
          the pipeline as the hiring does.
        </p>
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

      <div className="row" style={{ marginBottom: '1.1rem' }}>
        <button onClick={() => setShowForm((open) => !open)} className="btn ghost">
          {showForm ? 'Close' : 'Add a role you found elsewhere'}
        </button>
        <Link className="btn quiet" to="/jobs">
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

      {rows === null ? (
        <p className="meta">Loading your tracker…</p>
      ) : visible.length === 0 ? (
        <div className="empty">
          <h3>{rows.length === 0 ? 'Nothing tracked yet.' : 'Nothing in that column.'}</h3>
          <p className="small">
            {rows.length === 0
              ? 'Save a role from the library, paste one in from elsewhere, or run an evaluation and press “Save to tracker” on the report.'
              : 'Pick a different status, or show everything.'}
          </p>
          <div className="row">
            <Link className="btn sm" to="/jobs">
              Browse the role library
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
