import { useMemo, useState, type ChangeEvent } from 'react'
import { Link } from 'react-router-dom'
import {
  importTrackedJobs,
  type ImportTrackedJobsResult,
  type JobSource,
  type NewTrackedJob,
} from '../lib/api'
import { parseJobList, type ParsedImport } from '../lib/jobImport'

const SOURCES: Array<{ value: JobSource; label: string }> = [
  { value: 'LINKEDIN', label: 'LinkedIn' },
  { value: 'INDEED', label: 'Indeed' },
  { value: 'GLASSDOOR', label: 'Glassdoor' },
  { value: 'JOBSTREET', label: 'JobStreet' },
  { value: 'IMPORTED', label: 'Other list' },
]

const SAMPLE = `jobTitle,company,location,jobUrl,easyApply,postedAt
Senior Product Designer,Northstar,Remote,https://example.com/roles/1,true,2026-11-08
Staff Engineer,Current,London,https://example.com/roles/2,false,2026-11-07`

type Status = { kind: 'error' | 'ok' | 'info'; text: string }

function toRequestJob(job: ParsedImport['jobs'][number], source: JobSource): NewTrackedJob {
  return {
    jobTitle: job.jobTitle,
    company: job.company,
    location: job.location,
    jobUrl: job.jobUrl,
    jobDescription: job.jobDescription,
    easyApply: job.easyApply,
    postedAt: job.postedAt,
    source,
  }
}

function batchesOf<T>(items: T[], size: number) {
  const batches: T[][] = []
  for (let index = 0; index < items.length; index += size) {
    batches.push(items.slice(index, index + size))
  }
  return batches
}

/**
 * Import a list the customer already has. This page never reads a job board:
 * it parses a local file, previews the mapped roles, and writes them to the
 * tracker. Capturing a page the customer is viewing is the extension's job.
 */
export default function ImportJobs() {
  const [source, setSource] = useState<JobSource>('IMPORTED')
  const [text, setText] = useState('')
  const [fileName, setFileName] = useState('')
  const [importing, setImporting] = useState(false)
  const [result, setResult] = useState<ImportTrackedJobsResult | null>(null)
  const [status, setStatus] = useState<Status | null>(null)

  const parse = useMemo(() => {
    if (!text.trim()) return { parsed: null as ParsedImport | null, error: null as string | null }
    try {
      return { parsed: parseJobList(text, fileName || 'pasted list'), error: null as string | null }
    } catch (error) {
      return {
        parsed: null as ParsedImport | null,
        error: error instanceof Error ? error.message : 'Could not read that list.',
      }
    }
  }, [text, fileName])

  const parsed = parse.parsed
  const jobs = parsed?.jobs ?? []

  async function readFile(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0]
    if (!file) return
    setFileName(file.name)
    setResult(null)
    setStatus(null)
    try {
      setText(await file.text())
    } catch {
      setStatus({ kind: 'error', text: 'Could not read that file. Try pasting the list instead.' })
    }
  }

  async function runImport() {
    if (jobs.length === 0 || importing) return
    setImporting(true)
    setResult(null)
    setStatus(null)

    let created = 0
    let updated = 0
    let failed = 0
    const errors: string[] = []

    try {
      for (const batch of batchesOf(jobs, 200)) {
        const response = await importTrackedJobs({
          source,
          jobs: batch.map((job) => toRequestJob(job, source)),
        })
        created += response.created
        updated += response.updated
        failed += response.failed
        errors.push(...response.errors)
      }

      const total = jobs.length
      const summary: ImportTrackedJobsResult = { total, created, updated, failed, errors }
      setResult(summary)
      setStatus({
        kind: failed > 0 ? 'info' : 'ok',
        text:
          failed > 0
            ? `Imported ${created + updated} of ${total} roles. ${failed} row${failed === 1 ? '' : 's'} could not be saved.`
            : `Imported ${total} role${total === 1 ? '' : 's'} into your tracker.`,
      })
    } catch (error) {
      setStatus({
        kind: 'error',
        text: error instanceof Error ? error.message : 'Could not import those roles.',
      })
    } finally {
      setImporting(false)
    }
  }

  function clearList() {
    setText('')
    setFileName('')
    setResult(null)
    setStatus(null)
  }

  return (
    <div className="page import-page">
      <div className="page-head import-head">
        <p className="eyebrow">Import roles</p>
        <h1>Bring the jobs you already found.</h1>
        <p className="lede">
          Upload a CSV or JSON list, or capture a job page with the Pelagic extension. The roles land
          in your tracker with their source, posted date, and easy-apply label. Pelagic does not
          scrape LinkedIn, Indeed, Glassdoor, or JobStreet, and it does not submit applications on
          those sites.
        </p>
      </div>

      <div className="import-grid">
        <section className="panel import-panel">
          <div className="panel-head">
            <div>
              <p className="eyebrow">List import</p>
              <h2>Choose the source, then the file.</h2>
            </div>
            <Link className="btn ghost sm" to="/jobs">
              Back to job search
            </Link>
          </div>

          <div className="import-controls">
            <label className="field">
              <span>Source</span>
              <select value={source} onChange={(event) => setSource(event.target.value as JobSource)}>
                {SOURCES.map((option) => (
                  <option key={option.value} value={option.value}>
                    {option.label}
                  </option>
                ))}
              </select>
            </label>

            <label className="field import-file">
              <span>CSV or JSON file</span>
              <input type="file" accept=".csv,.json,.txt,text/csv,application/json" onChange={readFile} />
            </label>
          </div>

          <label className="field">
            <span>{fileName ? `Paste or edit ${fileName}` : 'Or paste a list'}</span>
            <textarea
              className="import-textarea"
              value={text}
              onChange={(event) => {
                setText(event.target.value)
                setResult(null)
                setStatus(null)
              }}
              placeholder={SAMPLE}
              spellCheck={false}
              rows={12}
            />
          </label>

          <p className="meta import-format-note">
            Header names are detected automatically: title, company, location, URL, description,
            easy apply, posted date. A headerless file is read in that order. Dates are read as
            YYYY-MM-DD or MM/DD/YYYY. Up to 500 roles per file; the tracker itself holds 500.
          </p>

          {parse.error && (
            <p className="status error" role="status">
              <span>{parse.error}</span>
            </p>
          )}

          {status && (
            <p className={`status ${status.kind}`} role="status">
              <span>{status.text}</span>
            </p>
          )}

          {result && result.errors.length > 0 && (
            <ul className="note-list import-errors">
              {result.errors.slice(0, 20).map((error) => (
                <li key={error}>{error}</li>
              ))}
              {result.errors.length > 20 && <li>{result.errors.length - 20} more rows failed.</li>}
            </ul>
          )}

          <div className="row import-actions">
            <button
              type="button"
              className="btn"
              onClick={() => void runImport()}
              disabled={importing || jobs.length === 0}
            >
              {importing
                ? 'Importing...'
                : jobs.length > 0
                  ? `Import ${jobs.length} role${jobs.length === 1 ? '' : 's'}`
                  : 'Import roles'}
            </button>
            {result && (
              <Link className="btn ghost" to="/tracker">
                Open tracker
              </Link>
            )}
            {(text || result) && (
              <button type="button" className="btn quiet" onClick={clearList}>
                Clear
              </button>
            )}
          </div>
        </section>

        <aside className="panel import-help">
          <p className="eyebrow">Capture a page</p>
          <h2>Already looking at the job?</h2>
          <p>
            Open the job on LinkedIn, Indeed, Glassdoor, JobStreet, or the employer's site, then press
            <strong> Capture this job</strong> in the Pelagic browser extension. It reads the posting
            you are viewing, including the easy-apply label, and saves it to the tracker.
          </p>
          <p className="meta">
            Capture is user-initiated. Nothing is collected in the background, and no third-party
            site is crawled.
          </p>
          <div className="import-help-rule" />
          <p className="eyebrow">Easy apply</p>
          <p>
            Easy apply is a label and a filter. The application still opens on the original site for
            the customer to review and send. Pelagic keeps its prepare-and-review boundary.
          </p>
        </aside>
      </div>

      {parsed && (
        <section className="panel import-preview">
          <div className="panel-head">
            <div>
              <p className="eyebrow">Preview</p>
              <h2>
                {jobs.length} ready
                {parsed.duplicates > 0 ? ` · ${parsed.duplicates} duplicate${parsed.duplicates === 1 ? '' : 's'} skipped` : ''}
              </h2>
            </div>
            <span className="tag">
              {parsed.mode === 'header' ? 'Header detected' : 'Column order'} · {parsed.headers.slice(0, 4).join(' · ')}
            </span>
          </div>

          {parsed.errors.length > 0 && (
            <ul className="note-list import-errors">
              {parsed.errors.slice(0, 10).map((error) => (
                <li key={error}>{error}</li>
              ))}
              {parsed.errors.length > 10 && <li>{parsed.errors.length - 10} more rows need attention.</li>}
            </ul>
          )}

          {jobs.length === 0 ? (
            <div className="empty">
              <h3>No roles could be read.</h3>
              <p>Check that the file has a title or company column, or use the sample format above.</p>
            </div>
          ) : (
            <div className="import-table-wrap">
              <table className="import-table">
                <thead>
                  <tr>
                    <th>Role</th>
                    <th>Company</th>
                    <th>Location</th>
                    <th>Easy apply</th>
                    <th>Posted</th>
                    <th>Link</th>
                  </tr>
                </thead>
                <tbody>
                  {jobs.slice(0, 12).map((job, index) => (
                    <tr key={`${job.jobUrl ?? job.jobTitle ?? 'row'}-${index}`}>
                      <td>{job.jobTitle ?? 'Untitled role'}</td>
                      <td>{job.company ?? '—'}</td>
                      <td>{job.location ?? '—'}</td>
                      <td>{job.easyApply ? <span className="pill easy">Easy apply</span> : '—'}</td>
                      <td>{job.postedAt ?? '—'}</td>
                      <td>
                        {job.jobUrl ? (
                          <a href={job.jobUrl} target="_blank" rel="noreferrer">
                            Open
                          </a>
                        ) : (
                          '—'
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
              {jobs.length > 12 && (
                <p className="meta">Showing the first 12 of {jobs.length} roles. The import uses all of them.</p>
              )}
            </div>
          )}
        </section>
      )}
    </div>
  )
}
