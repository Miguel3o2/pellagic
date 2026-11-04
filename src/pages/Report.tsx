import { useEffect, useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import ScoreRing from '../components/ScoreRing'
import Preparation from '../components/Preparation'
import { getTrackedJob, saveTrackedJob, type TrackedJobDetail } from '../lib/api'
import { loadReport, saveReport, savePendingJob } from '../lib/evaluate'
import type { EvaluationReport } from '../types'
import { track } from '../lib/analytics'

const VERDICT: Record<string, string> = {
  strong: 'Strong match',
  good: 'Good match',
  fair: 'Fair match',
  weak: 'Weak match',
}

/**
 * The report's three keyword states, in the same language the editor uses.
 * "Verified Skill" means the exact term is in the resume, not that the corpus
 * has proven a lift; the title says so on hover.
 */
const KEYWORD_LABEL: Record<string, string> = {
  matched: 'Verified Skill',
  partial: 'Related evidence',
  missing: 'Gap',
}

const KEYWORD_TITLE: Record<string, string> = {
  matched: 'The exact term appears in the resume text.',
  partial: 'A related term appears, but not this exact one.',
  missing: 'No supporting line was found in the resume.',
}

type SaveState = 'idle' | 'saving' | 'saved'

/**
 * The report for the last evaluation, or — with ?id=N — one that was saved to
 * the tracker, read back from the account rather than from this browser. That
 * is the whole point of the tracker: a report you kept is still here tomorrow.
 */
export default function Report() {
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const requested = params.get('id')
  const trackedId = requested && /^\d+$/.test(requested) ? Number(requested) : null

  const [report, setReport] = useState<EvaluationReport | null>(() => (trackedId ? null : loadReport()))
  const [detail, setDetail] = useState<TrackedJobDetail | null>(null)
  const [loading, setLoading] = useState(Boolean(trackedId))
  const [loadError, setLoadError] = useState<string | null>(null)
  const [saveState, setSaveState] = useState<SaveState>('idle')
  const [saveError, setSaveError] = useState<string | null>(null)

  useEffect(() => {
    if (trackedId === null) return
    let active = true
    getTrackedJob(trackedId)
      .then((loaded) => {
        if (!active) return
        setDetail(loaded)
        if (loaded.report) {
          // Keep the workspace in step: "auto-edit this resume" reads this copy.
          saveReport(loaded.report)
          setReport(loaded.report)
        } else {
          setLoadError('That saved role has not been scored yet.')
        }
        setLoading(false)
      })
      .catch((error: unknown) => {
        if (!active) return
        setLoadError((error as Error).message)
        setLoading(false)
      })
    return () => {
      active = false
    }
  }, [trackedId])

  async function saveToTracker() {
    if (!report) return
    setSaveState('saving')
    setSaveError(null)
    try {
      await saveTrackedJob({ report, source: 'EVALUATION' })
      track('job_tracked', { source: 'evaluation', overall: report.overall, verdict: report.verdict })
      setSaveState('saved')
    } catch (error) {
      track('job_track_failed', { source: 'evaluation' })
      setSaveState('idle')
      setSaveError((error as Error).message)
    }
  }

  /** Re-opens this exact posting in the workspace, description and all. */
  function workOnSavedPosting() {
    if (!detail || !report) return
    savePendingJob({
      id: `tracked-${detail.job.id}`,
      title: detail.job.jobTitle ?? report.job.title,
      company: detail.job.company ?? report.job.company,
      location: detail.job.location ?? report.job.location,
      type: report.job.type ?? 'Full-time',
      seniority: report.job.seniority ?? '',
      domain: report.job.domain ?? '',
      posted: report.job.posted ?? '',
      salary: report.job.salary ?? '',
      description: detail.jobDescription ?? report.job.description,
    })
    navigate('/evaluate')
  }

  if (loading) {
    return (
      <div className="page">
        <div className="page-head">
          <p className="eyebrow">Report</p>
          <h1>Opening your saved report…</h1>
        </div>
      </div>
    )
  }

  if (loadError) {
    return (
      <div className="page">
        <div className="page-head">
          <p className="eyebrow">Report</p>
          <h1>That report could not be opened.</h1>
          <p className="lede">{loadError}</p>
        </div>
        <div className="row">
          <Link className="btn" to="/tracker">
            Back to the tracker
          </Link>
          <Link className="btn ghost" to="/evaluate">
            Score something else
          </Link>
        </div>
      </div>
    )
  }

  if (!report) {
    return (
      <div className="page">
        <div className="page-head">
          <p className="eyebrow">Report</p>
          <h1>No report yet.</h1>
          <p className="lede">
            Run an evaluation first — nothing is scored until you ask for it. The report stays in this
            tab until you save it to your tracker.
          </p>
        </div>
        <Link className="btn" to="/evaluate">
          Go to the workspace
        </Link>
      </div>
    )
  }

  return (
    <div className="page">
      <div className="page-head">
        <p className="eyebrow">
          {detail ? 'Saved report' : 'Report'} · {new Date(report.createdAt).toLocaleString()}
        </p>
        <h1>
          {report.job.company}
          <br />
          {report.job.title}
        </h1>
        <p className="lede">
          Resume file {report.resumeName}. The overall figure is a weighted blend of five axes. Confidence
          is an estimate of how completely the document could be read — not a judgement about the person.
        </p>
      </div>

      <div className="report">
        <aside className="score-card">
          <p className="verdict">{VERDICT[report.verdict]}</p>
          <div className="ring-wrap">
            <ScoreRing value={report.overall} size={96} />
            <div>
              <div className="meta">Overall fit</div>
              <div className="meta">out of 100</div>
              <div className="meta" style={{ marginTop: '0.4rem' }}>
                Confidence {report.confidence}
              </div>
            </div>
          </div>

          <div className="axis-mini dark">
            {report.axes.map((axis) => (
              <div key={axis.key}>
                <label>
                  <span>
                    {axis.label} · w {Math.round(axis.weight * 100)}%
                  </span>
                  <span className="n">{axis.score}</span>
                </label>
                <div className="bar">
                  <i style={{ width: `${axis.score}%` }} />
                </div>
              </div>
            ))}
          </div>

          {detail ? (
            <button className="btn ghost wide" style={{ marginTop: '1.3rem' }} onClick={workOnSavedPosting}>
              Work on this posting
            </button>
          ) : (
            <Link
              className="btn ghost wide"
              to={`/evaluate?job=${report.job.id}`}
              style={{ marginTop: '1.3rem' }}
            >
              Auto-edit this resume
            </Link>
          )}

          <button
            className="btn wide"
            style={{ marginTop: '0.55rem' }}
            disabled={saveState !== 'idle'}
            onClick={() => void saveToTracker()}
          >
            {saveState === 'saving'
              ? 'Saving…'
              : saveState === 'saved'
                ? 'Saved to your tracker'
                : detail
                  ? 'Refresh in the tracker'
                  : 'Save to tracker'}
          </button>

          {saveState === 'saved' && (
            <p className="meta" style={{ marginTop: '0.6rem' }}>
              Kept against your account — it outlives this tab.{' '}
              <Link to="/tracker">Open the tracker</Link>.
            </p>
          )}
          {saveError && (
            <p className="meta" style={{ marginTop: '0.6rem', color: 'var(--bad)' }}>
              {saveError}
            </p>
          )}

          <Link className="btn ghost wide" to="/evaluate" style={{ marginTop: '0.55rem' }}>
            Score another
          </Link>
        </aside>

        <div>
          <section className="report-block">
            <p className="meta">Axis notes</p>
            {report.axes.map((axis) => (
              <p key={axis.key}>
                <strong>{axis.label}.</strong> {axis.rationale}
              </p>
            ))}
          </section>

          {report.reranker && (
            <section className="report-block">
              <p className="meta">Model second opinion · experimental</p>
              <p>
                <strong>{report.reranker.score}/100</strong> —{' '}
                {VERDICT[report.reranker.verdict] ?? report.reranker.verdict}.
              </p>
              <p className="meta">
                {report.reranker.note} Model: {report.reranker.model}.
              </p>
            </section>
          )}

          <section className="report-block">
            <p className="meta">Keyword coverage</p>
            <div className="keywords">
              {report.keywords.map((k) => (
                <span
                  key={k.term}
                  className={`chip ${k.status}`}
                  title={KEYWORD_TITLE[k.status]}
                >
                  {k.term} · {KEYWORD_LABEL[k.status] ?? k.status}
                </span>
              ))}
            </div>
          </section>

          <section className="report-block">
            <p className="meta">Evidence against the posting</p>
            <table className="table evidence-table">
              <thead>
                <tr>
                  <th>Requirement</th>
                  <th>Resume quote</th>
                </tr>
              </thead>
              <tbody>
                {report.evidence.map((row) => (
                  <tr key={row.requirement}>
                    <td>{row.requirement}</td>
                    <td>
                      {row.quote ? (
                        <div className="mono-block">{row.quote}</div>
                      ) : (
                        <span className="check-fail">No supporting line recovered</span>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </section>

          <div className="grid-2" style={{ marginBottom: '1rem' }}>
            <section className="report-block" style={{ marginBottom: 0 }}>
              <p className="meta">ATS parse</p>
              {report.ats.map((check) => (
                <p key={check.label}>
                  <strong className={check.pass ? 'check-pass' : 'check-fail'}>
                    {check.pass ? 'Pass' : 'Flag'} · {check.label}.
                  </strong>{' '}
                  {check.detail}
                </p>
              ))}
            </section>

            <section className="report-block" style={{ marginBottom: 0 }}>
              <p className="meta">Defensible next edits</p>
              {report.actions.map((action) => (
                <p key={action.title}>
                  <strong>
                    {action.impact === 'high' ? 'High' : 'Med'} · {action.title}.
                  </strong>{' '}
                  {action.body}
                </p>
              ))}
            </section>
          </div>

          {/* Keyed on the report so a different evaluation starts from a blank
              draft rather than showing the previous role's letter. */}
          <Preparation key={report.id} report={report} />

          <section className="report-block">
            <p className="meta">How to read this</p>
            <ul className="note-list">
              {report.notes.map((note) => (
                <li key={note}>{note}</li>
              ))}
            </ul>
          </section>
        </div>
      </div>
    </div>
  )
}
