import { useState } from 'react'
import { Link } from 'react-router-dom'
import { JOBS, SAMPLE_RESUME } from '../data/jobs'
import { evaluateResume } from '../lib/evaluate'
import type { AxisKey } from '../types'

const SAMPLE_NAME = 'priya-raman.txt'

const VERDICT_LABEL: Record<string, string> = {
  strong: 'Strong match',
  good: 'Good match',
  fair: 'Fair match',
  weak: 'Weak match',
}

const AXIS_NOTE: Record<AxisKey, string> = {
  skills: 'The problem skills the posting is actually about, matched through the ontology.',
  experience: 'Years mentioned, plus whether the work reads as production work.',
  stack: 'Tools and platforms named on the resume, not inferred from their cousins.',
  seniority: 'The title rank on the resume measured against the rank the posting asks for.',
  domain: 'Industry vocabulary, so a recruiter can place the work quickly.',
}

const SIGNAL_LABEL: Record<string, string> = {
  matched: 'in the text',
  partial: 'adjacent only',
  missing: 'not found',
}

const SPECIMENS = JOBS.map((job) => ({
  job,
  report: evaluateResume({ resumeText: SAMPLE_RESUME, resumeName: SAMPLE_NAME, job }),
}))

/**
 * A public specimen page.
 *
 * <p>Every figure here is computed in the browser from the bundled sample resume
 * and the bundled postings. The point is to make the report legible before a
 * visitor trusts it with their own resume: show the axis arithmetic, the exact
 * sentence behind a match, and the gaps that stay gaps.
 */
export default function Anatomy() {
  const [selectedId, setSelectedId] = useState(SPECIMENS[0]!.job.id)
  const active = SPECIMENS.find((item) => item.job.id === selectedId) ?? SPECIMENS[0]!
  const activeIndex = SPECIMENS.indexOf(active) + 1
  const report = active.report

  const rawTotal = report.axes.reduce((sum, axis) => sum + axis.score * axis.weight, 0)
  const matched = report.keywords.filter((keyword) => keyword.status === 'matched')
  const partial = report.keywords.filter((keyword) => keyword.status === 'partial')
  const missing = report.keywords.filter((keyword) => keyword.status === 'missing')
  const gaps = [...partial, ...missing]

  return (
    <div className="page anatomy-page">
      <header className="anatomy-hero">
        <div className="anatomy-hero-copy">
          <p className="eyebrow">Score anatomy</p>
          <h1>A score is a specimen, not a verdict.</h1>
          <p className="lede">
            This is a real report for the bundled sample resume and a real posting in the role library.
            Nothing below is typed in by hand. Open the axes, read the sentence behind a match, and look at
            the gaps the score refuses to fill.
          </p>
          <div className="hero-actions">
            <Link className="btn" to="/evaluate">
              Run your own resume
            </Link>
            <Link className="btn ghost" to="/method">
              Read the method
            </Link>
          </div>
        </div>

        <div className="anatomy-stamp" aria-label={`Specimen ${activeIndex}: overall fit ${report.overall}`}>
          <span className="meta">
            Specimen {String(activeIndex).padStart(2, '0')} / {String(SPECIMENS.length).padStart(2, '0')}
          </span>
          <div className="anatomy-big-score">{report.overall}</div>
          <span className={`score anatomy-verdict ${report.verdict}`}>{VERDICT_LABEL[report.verdict]}</span>
          <p className="meta">
            out of 100 · confidence {report.confidence} · {SAMPLE_NAME}
          </p>
        </div>
      </header>

      <section className="anatomy-selector" aria-label="Choose a posting">
        <div className="anatomy-selector-head">
          <p className="meta">Choose a specimen</p>
          <p className="meta">Same resume. Six different rooms.</p>
        </div>
        <div className="anatomy-rail">
          {SPECIMENS.map(({ job, report: specimenReport }, index) => {
            const isActive = job.id === active.job.id
            return (
              <button
                type="button"
                key={job.id}
                className={`anatomy-rail-item${isActive ? ' is-active' : ''}`}
                aria-pressed={isActive}
                onClick={() => setSelectedId(job.id)}
              >
                <span className="meta">
                  {String(index + 1).padStart(2, '0')} · {job.company}
                </span>
                <span className="anatomy-rail-title">{job.title}</span>
                <span className={`score ${specimenReport.verdict}`}>{specimenReport.overall}</span>
              </button>
            )
          })}
        </div>
      </section>

      <section className="anatomy-body">
        <div className="anatomy-main">
          <div className="anatomy-specimen-head">
            <div>
              <p className="meta">
                {active.job.company} · {active.job.location} · {active.job.type}
              </p>
              <h2>{active.job.title}</h2>
            </div>
            <span className="tag">{active.job.salary}</span>
          </div>

          <div className="anatomy-axis-list">
            {report.axes.map((axis) => (
              <article className="anatomy-axis" key={axis.key}>
                <div className="anatomy-axis-top">
                  <div>
                    <h3>{axis.label}</h3>
                    <p className="meta">{AXIS_NOTE[axis.key]}</p>
                  </div>
                  <div className="anatomy-axis-score">
                    {axis.score}
                    <span>/100</span>
                  </div>
                </div>
                <div className="anatomy-axis-bar">
                  <i style={{ width: `${axis.score}%` }} />
                </div>
                <div className="anatomy-axis-foot">
                  <span className="meta">weight {Math.round(axis.weight * 100)}%</span>
                  <span className="meta">contribution {(axis.score * axis.weight).toFixed(1)}</span>
                </div>
                <p className="anatomy-rationale">{axis.rationale}</p>
              </article>
            ))}
          </div>

          <div className="anatomy-equation">
            <div>
              <p className="meta">The arithmetic, not a mystery</p>
              <p className="mono-block">overall = clamp(Σ axis.score × weight, 32, 96)</p>
            </div>
            <p className="small">
              Weighted sum <b>{rawTotal.toFixed(1)}</b> → rounded and clamped to the 32–96 range →{' '}
              <b>{report.overall}</b>. The same resume and posting always produce this same report.
            </p>
          </div>
        </div>

        <aside className="anatomy-side">
          <section className="anatomy-side-card">
            <div className="anatomy-side-head">
              <p className="meta">Evidence in the resume</p>
              <span className="tag">{matched.length} matched</span>
            </div>
            {matched.length ? (
              <div className="anatomy-evidence-list">
                {matched.map((keyword) => (
                  <article className="anatomy-evidence" key={`${keyword.family}:${keyword.term}`}>
                    <div className="anatomy-evidence-head">
                      <span className="lib-chip">{keyword.term}</span>
                      <span className={`lib-gap-tag ${keyword.status}`}>{SIGNAL_LABEL[keyword.status]}</span>
                    </div>
                    {keyword.evidence ? (
                      <blockquote>{keyword.evidence}</blockquote>
                    ) : (
                      <p className="small muted">Matched, but no single sentence could be quoted.</p>
                    )}
                  </article>
                ))}
              </div>
            ) : (
              <p className="small muted">Nothing in this posting is covered by the sample resume.</p>
            )}
          </section>

          <section className="anatomy-side-card">
            <div className="anatomy-side-head">
              <p className="meta">Asked for, not shown</p>
              <span className="tag">{gaps.length} gaps</span>
            </div>
            {gaps.length ? (
              <ul className="anatomy-gap-list">
                {gaps.map((keyword) => (
                  <li key={`${keyword.family}:${keyword.term}`}>
                    <span>{keyword.term}</span>
                    <span className={`lib-gap-tag ${keyword.status}`}>{SIGNAL_LABEL[keyword.status]}</span>
                  </li>
                ))}
              </ul>
            ) : (
              <p className="small muted">Nothing in this posting is unaccounted for.</p>
            )}
            <p className="anatomy-side-note">
              A gap is reported, never inserted. The editor can only re-order or canonicalise text that is
              already on the resume.
            </p>
          </section>

          <section className="anatomy-side-card">
            <div className="anatomy-side-head">
              <p className="meta">What would move the number</p>
            </div>
            <div className="anatomy-action-list">
              {report.actions.slice(0, 2).map((action) => (
                <article key={action.title}>
                  <p className="anatomy-action-title">{action.title}</p>
                  <p className="small muted">{action.body}</p>
                </article>
              ))}
            </div>
            <Link className="btn ghost wide" to={`/evaluate?job=${active.job.id}`}>
              Open this posting in the workspace
            </Link>
          </section>
        </aside>
      </section>

      <section className="anatomy-caveat">
        <p className="meta">What this specimen cannot tell you</p>
        <div className="anatomy-caveat-grid">
          <p>
            It cannot see a referral, a portfolio, a conversation, or the timing of the role. Those often
            decide an application; this number only decides whether the document reaches the posting.
          </p>
          <p>
            Confidence tracks how completely the document could be read, not how good the candidate is. A
            confident low score is a reliable answer, not a kind one.
          </p>
        </div>
        <div className="row">
          <Link className="btn" to="/field-guide">
            Read the field guide
          </Link>
          <Link className="btn ghost" to="/role-library">
            Browse all six postings
          </Link>
        </div>
      </section>
    </div>
  )
}
