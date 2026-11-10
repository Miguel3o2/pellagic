import { useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { JOBS, SAMPLE_RESUME } from '../data/jobs'
import { evaluateResume } from '../lib/evaluate'
import { readUser } from '../lib/session'
import { saveTrackedJob } from '../lib/api'
import type { JobPosting } from '../types'

const SAMPLE_NAME = 'priya-raman.txt'

const VERDICT_LABEL: Record<string, string> = {
  strong: 'Strong match',
  good: 'Good match',
  fair: 'Fair match',
  weak: 'Weak match',
}

const VERDICT_BAND: Record<string, string> = {
  strong: '82 and above',
  good: '70 to 81',
  fair: '58 to 69',
  weak: 'below 58',
}

const DOMAINS = Array.from(new Set(JOBS.map((job) => job.domain))).sort()
const SENIORITIES = Array.from(new Set(JOBS.map((job) => job.seniority))).sort()

type SortKey = 'fit-desc' | 'fit-asc' | 'recent' | 'company'
type SaveState = 'saving' | 'saved' | 'error'

/** "2d ago" / "1w ago" → an age in days, for sorting. */
function postedDays(posted: string) {
  const match = /(\d+)\s*(d|w)/.exec(posted)
  if (!match) return Number.MAX_SAFE_INTEGER
  return Number(match[1]) * (match[2] === 'w' ? 7 : 1)
}

function initials(value: string) {
  const parts = value.split(/\s+/).filter(Boolean)
  return ((parts[0]?.[0] ?? '?') + (parts[1]?.[0] ?? '')).toUpperCase()
}

/**
 * The role library: every bundled posting, scored once against one resume so
 * the numbers can be read against each other.
 *
 * <p>The scores here are the sample's, not the visitor's — the page says so
 * rather than implying otherwise. A role saved from here is saved as a role
 * (title, company, posting) and deliberately without the report: putting the
 * sample's number into someone's tracker would be a score they never earned, and
 * the one thing this product does not do is dress up a number it cannot defend.
 */
export default function RoleLibrary() {
  const [query, setQuery] = useState('')
  const [domain, setDomain] = useState('all')
  const [seniority, setSeniority] = useState('all')
  const [sort, setSort] = useState<SortKey>('fit-desc')
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const [saveState, setSaveState] = useState<Record<string, SaveState>>({})
  const [saveError, setSaveError] = useState<{ id: string; message: string } | null>(null)

  const user = readUser()

  const scored = useMemo(
    () =>
      JOBS.map((job) => ({
        job,
        report: evaluateResume({ resumeText: SAMPLE_RESUME, resumeName: SAMPLE_NAME, job }),
      })),
    []
  )

  const rows = useMemo(() => {
    const needle = query.trim().toLowerCase()

    const kept = scored.filter(({ job }) => {
      if (domain !== 'all' && job.domain !== domain) return false
      if (seniority !== 'all' && job.seniority !== seniority) return false
      if (!needle) return true
      const haystack = [job.company, job.title, job.location, job.domain, job.description]
        .join(' ')
        .toLowerCase()
      return haystack.includes(needle)
    })

    const sorted = [...kept]
    switch (sort) {
      case 'fit-desc':
        sorted.sort((a, b) => b.report.overall - a.report.overall)
        break
      case 'fit-asc':
        sorted.sort((a, b) => a.report.overall - b.report.overall)
        break
      case 'recent':
        sorted.sort((a, b) => postedDays(a.job.posted) - postedDays(b.job.posted))
        break
      case 'company':
        sorted.sort((a, b) => a.job.company.localeCompare(b.job.company))
        break
    }
    return sorted
  }, [scored, query, domain, seniority, sort])

  // The selection survives filtering; if the chosen role is filtered out, the
  // best remaining one takes its place rather than the panel going blank.
  const active = rows.find((row) => row.job.id === selectedId) ?? rows[0] ?? null
  const narrowed = query.trim() !== '' || domain !== 'all' || seniority !== 'all'

  function clearFilters() {
    setQuery('')
    setDomain('all')
    setSeniority('all')
  }

  async function handleSave(job: JobPosting) {
    setSaveError(null)
    setSaveState((state) => ({ ...state, [job.id]: 'saving' }))
    try {
      await saveTrackedJob({
        jobTitle: job.title,
        company: job.company,
        location: job.location,
        jobDescription: job.description,
        source: 'LIBRARY',
        resumeName: SAMPLE_NAME,
      })
      setSaveState((state) => ({ ...state, [job.id]: 'saved' }))
    } catch (error) {
      setSaveState((state) => ({ ...state, [job.id]: 'error' }))
      setSaveError({
        id: job.id,
        message: error instanceof Error ? error.message : 'Could not save that role.',
      })
    }
  }

  function saveControl(job: JobPosting) {
    const state = saveState[job.id]

    if (!user) {
      return (
        <Link className="btn ghost" to="/login">
          Sign in to save
        </Link>
      )
    }
    if (state === 'saved') {
      return (
        <Link className="btn ghost" to="/tracker">
          Saved — open tracker
        </Link>
      )
    }
    return (
      <button type="button" className="btn ghost" onClick={() => handleSave(job)} disabled={state === 'saving'}>
        {state === 'saving' ? 'Saving…' : 'Save to tracker'}
      </button>
    )
  }

  return (
    <div className="page">
      <div className="page-head">
        <p className="eyebrow">Role library</p>
        <h1>Six postings, the same yardstick.</h1>
        <p className="lede">
          Every role here is scored in your browser against one bundled resume — Priya Raman, Staff ML
          Engineer — so the numbers are directly comparable. Pick a role to see which axis gave way, what
          it asks for that the sample does not contain, and where to take it next.
        </p>
        <p className="hero-note">
          These are demo scores, not yours. Your own come from the workspace. A role saved from here keeps
          its posting and arrives unscored, so the tracker never shows you a number you did not earn.
        </p>
      </div>

      <div className="filterbar">
        <label className="filter">
          <span className="meta">Search</span>
          <input
            type="search"
            value={query}
            placeholder="Company, title, or a phrase from the posting"
            onChange={(event) => setQuery(event.target.value)}
          />
        </label>

        <label className="filter">
          <span className="meta">Domain</span>
          <select value={domain} onChange={(event) => setDomain(event.target.value)}>
            <option value="all">All domains</option>
            {DOMAINS.map((value) => (
              <option key={value} value={value}>
                {value}
              </option>
            ))}
          </select>
        </label>

        <label className="filter">
          <span className="meta">Seniority</span>
          <select value={seniority} onChange={(event) => setSeniority(event.target.value)}>
            <option value="all">Any level</option>
            {SENIORITIES.map((value) => (
              <option key={value} value={value}>
                {value}
              </option>
            ))}
          </select>
        </label>

        <label className="filter">
          <span className="meta">Order</span>
          <select value={sort} onChange={(event) => setSort(event.target.value as SortKey)}>
            <option value="fit-desc">Fit, high to low</option>
            <option value="fit-asc">Fit, low to high</option>
            <option value="recent">Most recently posted</option>
            <option value="company">Company, A to Z</option>
          </select>
        </label>
      </div>

      <div className="resultbar">
        <p className="meta">
          {rows.length} of {JOBS.length} roles · sample resume: Priya Raman · scored in this browser
        </p>
        {narrowed && (
          <button type="button" className="link-btn" onClick={clearFilters}>
            Clear filters
          </button>
        )}
      </div>

      {rows.length === 0 || !active ? (
        <div className="empty">
          <h3>Nothing in the library matches that.</h3>
          <p className="small">
            The library holds six postings, so a phrase that appears in none of them returns nothing. Clear
            the filters, or paste your own description into the workspace.
          </p>
          <div className="row">
            <button type="button" className="btn ghost sm" onClick={clearFilters}>
              Clear filters
            </button>
            <Link className="btn sm" to="/evaluate">
              Evaluate your own posting
            </Link>
          </div>
        </div>
      ) : (
        <div className="lib-split">
          <div className="lib-list">
            {rows.map(({ job, report }) => {
              const isActive = active.job.id === job.id
              return (
                <button
                  type="button"
                  key={job.id}
                  className={`lib-row${isActive ? ' is-active' : ''}`}
                  onClick={() => setSelectedId(job.id)}
                  aria-pressed={isActive}
                >
                  <span className="role-avatar" aria-hidden="true">
                    {initials(job.company)}
                  </span>
                  <span className="lib-row-main">
                    <span className="meta">
                      {job.company} · {job.location} · posted {job.posted}
                    </span>
                    <span className="lib-row-title">{job.title}</span>
                    <span className="lib-row-tags">
                      <span className="tag">{job.seniority}</span>
                      <span className="tag">{job.domain}</span>
                      <span className="tag">{job.salary}</span>
                    </span>
                  </span>
                  <span className="lib-row-score">
                    <span className={`score ${report.verdict}`}>{report.overall}</span>
                    <span className="meta">{VERDICT_LABEL[report.verdict]}</span>
                  </span>
                </button>
              )
            })}
          </div>

          <aside className="lib-detail" aria-labelledby="role-detail-title">
            <div className="lib-detail-head">
              <p className="meta">
                {active.job.company} · {active.job.location} · {active.job.type}
              </p>
              <h2 id="role-detail-title">{active.job.title}</h2>
              <div className="role-meta">
                <span className="tag">{active.job.seniority}</span>
                <span className="tag">{active.job.domain}</span>
                <span className="tag">{active.job.salary}</span>
              </div>
            </div>

            <div className="lib-score-band">
              <span className={`score lib-score ${active.report.verdict}`}>{active.report.overall}</span>
              <div>
                <p className="lib-verdict">{VERDICT_LABEL[active.report.verdict]}</p>
                <p className="meta">out of 100 · confidence {active.report.confidence}</p>
              </div>
            </div>

            <div className="axis-mini">
              {active.report.axes.map((axis) => (
                <div key={axis.key}>
                  <label>
                    <span>{axis.label}</span>
                    <span className="n">{axis.score}</span>
                  </label>
                  <div className="bar">
                    <i style={{ width: `${axis.score}%` }} />
                  </div>
                </div>
              ))}
            </div>

            {(() => {
              const matched = active.report.keywords.filter((keyword) => keyword.status === 'matched')
              const gaps = active.report.keywords.filter((keyword) => keyword.status !== 'matched')
              const advice = active.report.actions[0]
              return (
                <>
                  <div className="lib-section">
                    <p className="meta">Matched in the sample resume</p>
                    {matched.length ? (
                      <div className="lib-chips">
                        {matched.map((keyword) => (
                          <span className="lib-chip" key={`${keyword.family}:${keyword.term}`}>
                            {keyword.term}
                          </span>
                        ))}
                      </div>
                    ) : (
                      <p className="small muted">Nothing in this posting is covered by the sample.</p>
                    )}
                  </div>

                  <div className="lib-section">
                    <p className="meta">Asked for, not shown in the sample</p>
                    {gaps.length ? (
                      <ul className="lib-gaps">
                        {gaps.map((keyword) => (
                          <li key={`${keyword.family}:${keyword.term}`}>
                            <span>{keyword.term}</span>
                            <span className={`lib-gap-tag ${keyword.status}`}>{keyword.status}</span>
                          </li>
                        ))}
                      </ul>
                    ) : (
                      <p className="small muted">Nothing in this posting is unaccounted for.</p>
                    )}
                  </div>

                  {advice && (
                    <div className="lib-section">
                      <p className="meta">What would move the number</p>
                      <p className="lib-advice">{advice.title}</p>
                      <p className="small muted">{advice.body}</p>
                    </div>
                  )}
                </>
              )
            })()}

            <div className="lib-actions">
              <Link className="btn" to={`/evaluate?job=${active.job.id}`}>
                Open in workspace
              </Link>
              {saveControl(active.job)}
            </div>

            {saveError?.id === active.job.id && <p className="lib-error">{saveError.message}</p>}

            <p className="lib-note">
              The tracker keeps the role and its posting. It will not show a fit figure until you score it
              against your own resume.
            </p>
          </aside>
        </div>
      )}

      <section className="legend">
        <p className="meta mb-1">How a fit band is decided</p>
        <ul>
          {(Object.keys(VERDICT_BAND) as Array<keyof typeof VERDICT_BAND>).map((verdict) => (
            <li key={verdict}>
              <span className={`score ${verdict}`}>{VERDICT_LABEL[verdict]}</span>
              <span className="small muted">{VERDICT_BAND[verdict]}</span>
            </li>
          ))}
        </ul>
        <p className="meta">
          The overall score is the weighted blend of five axes — weights and the arithmetic are published
          on the method page.
        </p>
      </section>
    </div>
  )
}
