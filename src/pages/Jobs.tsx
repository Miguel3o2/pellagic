import { useEffect, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import {
  createSavedSearch,
  deleteSavedSearch,
  getSourcedJob,
  getSourcingStatus,
  listSavedSearches,
  listSourcedJobs,
  matchSourcedJobs,
  refreshSourcing,
  reportSourcedJobExpired,
  saveSourcedJob,
  undoSourcedJobExpired,
  updateSavedSearch,
  type SavedSearch,
  type SourcedJob,
  type SourcedJobDetail,
  type SourcingProvider,
  type SourcingSalaryPeriod,
  type SourcingStatus,
  type SourcingWorkMode,
} from '../lib/api'
import { track } from '../lib/analytics'

type Tone = 'ok' | 'error' | 'info'

interface Note {
  tone: Tone
  text: string
}

const PAGE_SIZE = 20

const PROVIDERS: Array<{ value: SourcingProvider | ''; label: string }> = [
  { value: '', label: 'All boards' },
  { value: 'greenhouse', label: 'Greenhouse' },
  { value: 'lever', label: 'Lever' },
  { value: 'ashby', label: 'Ashby' },
  { value: 'remoteok', label: 'Remote OK' },
  { value: 'remotive', label: 'Remotive' },
  { value: 'arbeitnow', label: 'Arbeitnow' },
  { value: 'adzuna', label: 'Adzuna' },
  { value: 'jooble', label: 'Jooble' },
  { value: 'careerjet', label: 'Careerjet' },
]

const WORK_MODES: Array<{ value: SourcingWorkMode | ''; label: string }> = [
  { value: '', label: 'Anywhere' },
  { value: 'REMOTE', label: 'Remote' },
  { value: 'HYBRID', label: 'Hybrid' },
  { value: 'ONSITE', label: 'On-site' },
]

const DATE_WINDOWS: Array<{ value: number | ''; label: string }> = [
  { value: '', label: 'Any time' },
  { value: 7, label: 'Last 7 days' },
  { value: 14, label: 'Last 14 days' },
  { value: 30, label: 'Last 30 days' },
  { value: 90, label: 'Last 90 days' },
]

/**
 * The currencies this feed can honestly filter by. The list is short on
 * purpose: it names the places the configured boards cover, not every ISO
 * code. There is no conversion between them, so a filter is a currency plus
 * an annual figure, never a single "salary" number.
 */
const SALARY_CURRENCIES: Array<{ value: string; label: string }> = [
  { value: 'GBP', label: 'GBP (£)' },
  { value: 'EUR', label: 'EUR (€)' },
  { value: 'USD', label: 'USD ($)' },
  { value: 'INR', label: 'INR (₹)' },
  { value: 'AED', label: 'AED' },
  { value: 'SAR', label: 'SAR' },
  { value: 'QAR', label: 'QAR' },
  { value: 'CAD', label: 'CAD (C$)' },
  { value: 'AUD', label: 'AUD (A$)' },
  { value: 'SGD', label: 'SGD (S$)' },
  { value: 'CHF', label: 'CHF' },
  { value: 'PLN', label: 'PLN' },
  { value: 'ZAR', label: 'ZAR' },
]

const PERIOD_LABELS: Record<SourcingSalaryPeriod, string> = {
  YEAR: 'a year',
  MONTH: 'a month',
  WEEK: 'a week',
  DAY: 'a day',
  HOUR: 'an hour',
}

/** The filters the feed is currently showing, as one object. */
interface FeedFilters {
  query: string
  provider: SourcingProvider | ''
  location: string
  workMode: SourcingWorkMode | ''
  postedWithinDays: number | ''
  salaryOnly: boolean
  minSalary: number | ''
  salaryCurrency: string
}

const EMPTY_FILTERS: FeedFilters = {
  query: '',
  provider: '',
  location: '',
  workMode: '',
  postedWithinDays: '',
  salaryOnly: false,
  minSalary: '',
  salaryCurrency: '',
}

function formatMoney(amount: number, currency: string | null) {
  try {
    return new Intl.NumberFormat(undefined, {
      style: currency ? 'currency' : 'decimal',
      currency: currency ?? undefined,
      maximumFractionDigits: 0,
    }).format(amount)
  } catch {
    // An unknown three-letter code is still worth showing; Intl refuses it.
    return `${currency ?? ''} ${Math.round(amount).toLocaleString()}`.trim()
  }
}

/**
 * The card shows the compact range the provider stated, because a provider's
 * prose can run to a paragraph. The prose is not lost: the detail panel prints
 * it verbatim. Numbers are only formatted when the provider gave a structured
 * range, and the period is stated so a monthly figure is never read as annual.
 */
function formatSalary(job: SourcedJob) {
  const period = job.salaryPeriod ? ` ${PERIOD_LABELS[job.salaryPeriod]}` : ''
  if (job.salaryMin != null && job.salaryMax != null) {
    return job.salaryMin === job.salaryMax
      ? `${formatMoney(job.salaryMin, job.salaryCurrency)}${period}`
      : `${formatMoney(job.salaryMin, job.salaryCurrency)} – ${formatMoney(
          job.salaryMax,
          job.salaryCurrency
        )}${period}`
  }
  if (job.salaryMin != null) {
    return `From ${formatMoney(job.salaryMin, job.salaryCurrency)}${period}`
  }
  if (job.salaryMax != null) {
    return `Up to ${formatMoney(job.salaryMax, job.salaryCurrency)}${period}`
  }
  return job.salaryText
}

/** A saved row back into the filter shape the form and the feed use. */
function savedFilters(search: SavedSearch): FeedFilters {
  return {
    query: search.query ?? '',
    provider: (search.provider ?? '') as SourcingProvider | '',
    location: search.location ?? '',
    workMode: (search.workMode ?? '') as SourcingWorkMode | '',
    postedWithinDays: search.postedWithinDays ?? '',
    salaryOnly: search.salaryOnly,
    minSalary: search.minSalary ?? '',
    salaryCurrency: search.salaryCurrency ?? '',
  }
}

/**
 * The whole row, because an update replaces every filter rather than patching
 * one field. Sending only the name and the digest switch would quietly clear
 * the filters the person saved.
 */
function savedSearchInput(search: SavedSearch, digestEnabled: boolean) {
  const filters = savedFilters(search)
  return {
    name: search.name,
    query: filters.query,
    provider: filters.provider,
    location: filters.location,
    workMode: filters.workMode,
    postedWithinDays: filters.postedWithinDays,
    salaryOnly: filters.salaryOnly,
    minSalary: filters.minSalary,
    salaryCurrency: filters.salaryCurrency,
    digestEnabled,
  }
}

/** A one-line reminder of what a saved search narrows, in the form's words. */
function describeSavedSearch(search: SavedSearch) {
  const parts: string[] = []
  if (search.query) parts.push(`“${search.query}”`)
  if (search.location) parts.push(search.location)
  if (search.provider) {
    parts.push(PROVIDERS.find((provider) => provider.value === search.provider)?.label ?? search.provider)
  }
  if (search.workMode) {
    parts.push(WORK_MODES.find((mode) => mode.value === search.workMode)?.label ?? search.workMode)
  }
  if (search.postedWithinDays) parts.push(`posted in ${search.postedWithinDays} days`)
  if (search.salaryOnly) parts.push('states pay')
  if (search.minSalary) {
    parts.push(
      `${search.salaryCurrency ?? ''} ${search.minSalary.toLocaleString()} or more a year`.trim()
    )
  }
  return parts.length > 0 ? parts.join(' · ') : 'The whole feed'
}

/**
 * The feed is not US-only, but a plain location box does not tell a person
 * where to start outside the US. These are examples, not a taxonomy: the
 * location filter is still a text match against the employer's own field.
 */
const REGIONS: Array<{ name: string; places: string[] }> = [
  { name: 'United Kingdom', places: ['London', 'Manchester', 'Edinburgh'] },
  { name: 'European Union', places: ['Berlin', 'Amsterdam', 'Dublin', 'Paris'] },
  { name: 'India', places: ['Bengaluru', 'Hyderabad', 'Pune', 'Gurugram'] },
  { name: 'Gulf', places: ['Dubai', 'Abu Dhabi', 'Riyadh', 'Doha'] },
  { name: 'United States', places: ['New York', 'San Francisco', 'Austin', 'Seattle'] },
]

function formatStamp(value: string | null) {
  if (!value) return null
  const date = new Date(value.replace(/\.\d+$/, ''))
  if (Number.isNaN(date.getTime())) return null
  return date.toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' })
}

function postedLabel(value: string | null) {
  if (!value) return null
  const date = new Date(value.replace(/\.\d+$/, ''))
  if (Number.isNaN(date.getTime())) return null
  return date.toLocaleDateString(undefined, { month: 'short', day: 'numeric' })
}

function NoteLine({ note }: { note: Note }) {
  return (
    <p className={`status ${note.tone}`} role="status">
      <span>{note.text}</span>
    </p>
  )
}

/**
 * The job search. Public postings are read from employers' own applicant
 * tracking systems, searched here, and scored against the resume on the
 * account. Saving a role creates the tracker row; nothing on this page applies
 * for the customer.
 */
export default function Jobs() {
  const [items, setItems] = useState<SourcedJob[]>([])
  const [page, setPage] = useState(0)
  const [total, setTotal] = useState(0)
  const [hasMore, setHasMore] = useState(false)
  const [loading, setLoading] = useState(true)
  const [loadingMore, setLoadingMore] = useState(false)
  const [loadError, setLoadError] = useState('')

  const [queryDraft, setQueryDraft] = useState('')
  const [providerDraft, setProviderDraft] = useState<SourcingProvider | ''>('')
  const [locationDraft, setLocationDraft] = useState('')
  const [workModeDraft, setWorkModeDraft] = useState<SourcingWorkMode | ''>('')
  const [dateDraft, setDateDraft] = useState<number | ''>('')
  const [salaryOnlyDraft, setSalaryOnlyDraft] = useState(false)
  const [minSalaryDraft, setMinSalaryDraft] = useState<number | ''>('')
  const [currencyDraft, setCurrencyDraft] = useState('')
  const [applied, setApplied] = useState<FeedFilters>(EMPTY_FILTERS)

  const [status, setStatus] = useState<Note | null>(null)
  const [sourcingStatus, setSourcingStatus] = useState<SourcingStatus | null>(null)
  const [refreshErrors, setRefreshErrors] = useState<string[]>([])
  const [refreshBusy, setRefreshBusy] = useState(false)
  const [matchBusy, setMatchBusy] = useState(false)
  const [minOverall, setMinOverall] = useState(70)
  const [rescoreSkipped, setRescoreSkipped] = useState(false)
  const [busyId, setBusyId] = useState<number | null>(null)

  const [savedSearches, setSavedSearches] = useState<SavedSearch[]>([])
  const [savedSearchName, setSavedSearchName] = useState('')
  const [savedSearchDigest, setSavedSearchDigest] = useState(true)
  const [savedSearchBusy, setSavedSearchBusy] = useState(false)
  const [savedSearchError, setSavedSearchError] = useState('')

  const [openId, setOpenId] = useState<number | null>(null)
  const [details, setDetails] = useState<Record<number, SourcedJobDetail>>({})
  const [detailBusy, setDetailBusy] = useState<number | null>(null)
  const [detailErrors, setDetailErrors] = useState<Record<number, string>>({})
  const [reportBusy, setReportBusy] = useState<number | null>(null)

  useEffect(() => {
    void loadFirst(EMPTY_FILTERS)
    void loadStatus()
    void loadSavedSearches()
    // The first read is the page load. Later reads are explicit filters or a
    // refresh from a button.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  async function loadFirst(filters: FeedFilters) {
    setLoading(true)
    setLoadError('')
    try {
      const data = await listSourcedJobs({
        q: filters.query,
        provider: filters.provider,
        location: filters.location,
        workMode: filters.workMode,
        postedWithinDays: filters.postedWithinDays,
        salaryOnly: filters.salaryOnly,
        minSalary: filters.minSalary,
        salaryCurrency: filters.salaryCurrency,
        page: 0,
        limit: PAGE_SIZE,
      })
      setItems(data.items)
      setTotal(data.total)
      setPage(0)
      setHasMore(data.hasMore)
    } catch (error) {
      setLoadError(error instanceof Error ? error.message : 'Could not load jobs')
    } finally {
      setLoading(false)
    }
  }

  async function loadMore() {
    setLoadingMore(true)
    try {
      const next = page + 1
      const data = await listSourcedJobs({
        q: applied.query,
        provider: applied.provider,
        location: applied.location,
        workMode: applied.workMode,
        postedWithinDays: applied.postedWithinDays,
        salaryOnly: applied.salaryOnly,
        minSalary: applied.minSalary,
        salaryCurrency: applied.salaryCurrency,
        page: next,
        limit: PAGE_SIZE,
      })
      setItems((current) => {
        const seen = new Set(current.map((item) => item.id))
        return [...current, ...data.items.filter((item) => !seen.has(item.id))]
      })
      setPage(next)
      setTotal(data.total)
      setHasMore(data.hasMore)
    } catch (error) {
      setStatus({
        tone: 'error',
        text: error instanceof Error ? error.message : 'Could not load more jobs',
      })
    } finally {
      setLoadingMore(false)
    }
  }

  async function loadStatus() {
    try {
      setSourcingStatus(await getSourcingStatus())
    } catch (error) {
      setStatus({
        tone: 'error',
        text: error instanceof Error ? error.message : 'Could not load job search status',
      })
    }
  }

  async function loadSavedSearches() {
    try {
      setSavedSearches(await listSavedSearches())
      setSavedSearchError('')
    } catch (error) {
      setSavedSearchError(
        error instanceof Error ? error.message : 'Could not load your saved searches'
      )
    }
  }

  /**
   * Saves what the form currently shows, then applies it. Saving the last
   * submitted query instead would be a different search from the one on screen
   * whenever someone edits a field and clicks save without searching first.
   */
  async function saveCurrentSearch(event: FormEvent) {
    event.preventDefault()
    const name = savedSearchName.trim()
    if (!name) {
      setSavedSearchError('Give the search a name so you can recognise it later.')
      return
    }
    const filters = draftFilters()
    setSavedSearchBusy(true)
    setSavedSearchError('')
    try {
      const created = await createSavedSearch({
        name,
        query: filters.query,
        provider: filters.provider,
        location: filters.location,
        workMode: filters.workMode,
        postedWithinDays: filters.postedWithinDays,
        salaryOnly: filters.salaryOnly,
        minSalary: filters.minSalary,
        salaryCurrency: filters.salaryCurrency,
        digestEnabled: savedSearchDigest,
      })
      setSavedSearches((current) => [created, ...current])
      setSavedSearchName('')
      setStatus({ tone: 'ok', text: `Saved “${created.name}”.` })
      runSearch(filters)
    } catch (error) {
      setSavedSearchError(error instanceof Error ? error.message : 'Could not save that search')
    } finally {
      setSavedSearchBusy(false)
    }
  }

  function applySavedSearch(search: SavedSearch) {
    const filters = savedFilters(search)
    setQueryDraft(filters.query)
    setProviderDraft(filters.provider)
    setLocationDraft(filters.location)
    setWorkModeDraft(filters.workMode)
    setDateDraft(filters.postedWithinDays)
    setSalaryOnlyDraft(filters.salaryOnly)
    setMinSalaryDraft(filters.minSalary)
    setCurrencyDraft(filters.salaryCurrency)
    runSearch(filters)
  }

  async function toggleSavedSearchDigest(search: SavedSearch) {
    setSavedSearchBusy(true)
    setSavedSearchError('')
    try {
      const updated = await updateSavedSearch(
        search.id,
        savedSearchInput(search, !search.digestEnabled)
      )
      setSavedSearches((current) => current.map((row) => (row.id === updated.id ? updated : row)))
    } catch (error) {
      setSavedSearchError(
        error instanceof Error ? error.message : 'Could not change that email setting'
      )
    } finally {
      setSavedSearchBusy(false)
    }
  }

  async function removeSavedSearch(search: SavedSearch) {
    setSavedSearchBusy(true)
    setSavedSearchError('')
    try {
      await deleteSavedSearch(search.id)
      setSavedSearches((current) => current.filter((row) => row.id !== search.id))
    } catch (error) {
      setSavedSearchError(
        error instanceof Error ? error.message : 'Could not delete that saved search'
      )
    } finally {
      setSavedSearchBusy(false)
    }
  }

  /**
   * The form's current values, so a region chip keeps a typed query rather than
   * discarding it, and so a submit never reads a stale copy of the drafts.
   */
  function draftFilters(overrides: Partial<FeedFilters> = {}): FeedFilters {
    return {
      query: queryDraft.trim(),
      provider: providerDraft,
      location: locationDraft.trim(),
      workMode: workModeDraft,
      postedWithinDays: dateDraft,
      salaryOnly: salaryOnlyDraft,
      minSalary: minSalaryDraft,
      salaryCurrency: currencyDraft,
      ...overrides,
    }
  }

  function runSearch(next: FeedFilters) {
    setApplied(next)
    setOpenId(null)
    void loadFirst(next)
  }

  function applyFilters(event: FormEvent) {
    event.preventDefault()
    runSearch(draftFilters())
  }

  function searchPlace(place: string) {
    setLocationDraft(place)
    runSearch(draftFilters({ location: place }))
  }

  function clearFilters() {
    setQueryDraft('')
    setProviderDraft('')
    setLocationDraft('')
    setWorkModeDraft('')
    setDateDraft('')
    setSalaryOnlyDraft(false)
    setMinSalaryDraft('')
    setCurrencyDraft('')
    runSearch(EMPTY_FILTERS)
  }

  async function refreshBoards() {
    setRefreshBusy(true)
    setStatus(null)
    setRefreshErrors([])
    try {
      const result = await refreshSourcing()
      track('sourcing_refreshed', {
        boards_attempted: result.boardsAttempted,
        boards_succeeded: result.boardsSucceeded,
        jobs_created: result.jobsCreated,
        jobs_updated: result.jobsUpdated,
        jobs_deactivated: result.jobsDeactivated,
      })
      setRefreshErrors(result.errors)
      // A refresh can change a posting's description or retire it, so cached
      // detail panels from before the read are no longer evidence.
      setDetails({})
      setDetailErrors({})
      setOpenId(null)
      setStatus({
        tone: result.errors.length ? 'info' : 'ok',
        text:
          result.boardsAttempted === 0
            ? 'No job boards are configured on this server. Ask the operator to enable the feed.'
            : `Read ${result.boardsSucceeded} of ${result.boardsAttempted} boards. ` +
              `${result.jobsCreated} new, ${result.jobsUpdated} updated, ` +
              `${result.jobsDeactivated} no longer listed.`,
      })
      await Promise.all([
        loadFirst(applied),
        loadStatus(),
      ])
    } catch (error) {
      track('sourcing_refresh_failed')
      setStatus({
        tone: 'error',
        text: error instanceof Error ? error.message : 'Could not refresh the job boards',
      })
    } finally {
      setRefreshBusy(false)
    }
  }

  async function matchRoles() {
    setMatchBusy(true)
    setStatus(null)
    try {
      const result = await matchSourcedJobs({
        limit: 25,
        minOverall,
        rescoreSkipped,
      })
      // Re-scoring is a one-shot request after a resume edit. Leaving it ticked
      // would clear the skips the run just recorded on the next click.
      if (rescoreSkipped) setRescoreSkipped(false)
      track('sourcing_matched', {
        considered: result.considered,
        saved: result.saved,
        skipped: result.skipped,
        failed: result.failed,
        min_overall: minOverall,
      })
      setStatus({
        tone: result.saved > 0 ? 'ok' : 'info',
        text:
          result.considered === 0
            ? 'Nothing new to score. Refresh the boards, or re-score roles you passed over.'
            : `Scored ${result.considered} posting${result.considered === 1 ? '' : 's'} against ` +
              `${result.resumeName}: ${result.saved} saved, ${result.skipped} passed over` +
              `${result.failed ? `, ${result.failed} failed` : ''}.`,
      })
      await Promise.all([
        loadFirst(applied),
        loadStatus(),
      ])
    } catch (error) {
      track('sourcing_match_failed')
      setStatus({
        tone: 'error',
        text: error instanceof Error ? error.message : 'Could not score jobs',
      })
    } finally {
      setMatchBusy(false)
    }
  }

  async function saveJob(job: SourcedJob) {
    setBusyId(job.id)
    setStatus(null)
    try {
      const result = await saveSourcedJob(job.id)
      setItems((current) =>
        current.map((item) =>
          item.id === job.id
            ? {
                ...item,
                saved: true,
                trackedJobId: result.job.id,
                matchStatus: 'SAVED',
                matchScore: result.job.overall,
              }
            : item
        )
      )
      track('sourced_job_saved', { overall: result.job.overall ?? null })
      setStatus({
        tone: 'ok',
        text: `Saved to your tracker with a score of ${result.job.overall ?? '-'}.`,
      })
      await loadStatus()
    } catch (error) {
      track('sourced_job_save_failed')
      setStatus({
        tone: 'error',
        text: error instanceof Error ? error.message : 'Could not save that job',
      })
    } finally {
      setBusyId(null)
    }
  }

  async function toggleDetail(id: number) {
    if (openId === id) {
      setOpenId(null)
      return
    }
    setOpenId(id)
    if (details[id]) return

    setDetailBusy(id)
    setDetailErrors((current) => {
      const next = { ...current }
      delete next[id]
      return next
    })
    try {
      const detail = await getSourcedJob(id)
      setDetails((current) => ({ ...current, [id]: detail }))
    } catch (error) {
      setDetailErrors((current) => ({
        ...current,
        [id]: error instanceof Error ? error.message : 'Could not open that job',
      }))
    } finally {
      setDetailBusy(null)
    }
  }

  /**
   * A report is account-scoped, so the card stays where it is until the next
   * read and says what happened. Removing it from the list mid-click would make
   * an undo impossible to reach.
   */
  async function setExpiredReport(job: SourcedJob, reported: boolean) {
    setReportBusy(job.id)
    try {
      if (reported) {
        await reportSourcedJobExpired(job.id)
      } else {
        await undoSourcedJobExpired(job.id)
      }
      setDetails((current) => {
        const existing = current[job.id]
        return existing
          ? { ...current, [job.id]: { ...existing, reportedExpired: reported } }
          : current
      })
      setStatus({
        tone: 'ok',
        text: reported
          ? 'Hidden from your feed and from scoring. The posting is not closed for anyone else.'
          : 'The posting is back in your feed.',
      })
    } catch (error) {
      setStatus({
        tone: 'error',
        text: error instanceof Error ? error.message : 'Could not change that report',
      })
    } finally {
      setReportBusy(null)
    }
  }

  const lastRefresh = sourcingStatus?.lastRefresh ?? null
  const lastRefreshAt = lastRefresh ? formatStamp(lastRefresh.finishedAt) : null
  // `total` is the filtered count, so an empty search result is not the same as
  // an empty feed. The status count is what distinguishes them.
  const feedEmpty = (sourcingStatus?.activeJobs ?? total) === 0
  const narrowed =
    applied.query !== '' ||
    applied.provider !== '' ||
    applied.location !== '' ||
    applied.workMode !== '' ||
    applied.postedWithinDays !== '' ||
    applied.salaryOnly ||
    applied.minSalary !== '' ||
    applied.salaryCurrency !== ''

  // A floor without a currency would mean comparing pounds with euros. The
  // server refuses it, so the form refuses it too and says why.
  const salaryFloorMissingCurrency =
    minSalaryDraft !== '' && Number(minSalaryDraft) > 0 && currencyDraft === ''

  return (
    <div className="page jobs-page">
      <div className="page-head jobs-head">
        <p className="eyebrow">Job search</p>
        <h1>Find roles worth your time.</h1>
        <p className="lede">
          Search live postings from employers' public applicant tracking systems and public job
          feeds, or import a list from LinkedIn, Indeed, Glassdoor, or JobStreet. Score the roles
          against the resume on your account, and send the ones you want to pursue straight to your
          tracker. Nothing here applies for you, and Pelagic does not scrape those job boards.
        </p>
        <div className="row jobs-head-actions">
          <Link className="btn ghost" to="/tracker">
            Open your tracker
          </Link>
          <Link className="btn quiet" to="/account#resume">
            Resume on account
          </Link>
        </div>
      </div>

      {sourcingStatus && !sourcingStatus.enabled && (
        <p className="note mb-1">
          Job search is disabled on this server. Ask the operator to enable it before refreshing.
        </p>
      )}

      {sourcingStatus && sourcingStatus.enabled && sourcingStatus.boards.length === 0 && (
        <p className="note mb-1">
          No job boards are configured yet. Ask whoever runs this service to add the employers and
          feeds you want; the feed supports Greenhouse, Lever, Ashby, Remote OK, Remotive, Arbeitnow,
          Adzuna, Jooble and Careerjet.
        </p>
      )}

      {sourcingStatus && !sourcingStatus.hasResume && (
        <p className="note mb-1">
          No resume is on your account yet. <Link to="/account#resume">Add one</Link> before scoring or
          saving a job.
        </p>
      )}

      <form className="job-search" onSubmit={applyFilters}>
        <div className="job-search-main">
          <label className="field job-search-query">
            <span>What are you looking for?</span>
            <input
              type="search"
              value={queryDraft}
              maxLength={120}
              autoFocus
              placeholder="Job title, company, or keyword"
              onChange={(event) => setQueryDraft(event.target.value)}
            />
          </label>
          <label className="field">
            <span>Location</span>
            <input
              type="search"
              value={locationDraft}
              maxLength={120}
              placeholder="City, region or country"
              onChange={(event) => setLocationDraft(event.target.value)}
            />
          </label>
          <label className="field">
            <span>Work mode</span>
            <select
              value={workModeDraft}
              onChange={(event) => setWorkModeDraft(event.target.value as SourcingWorkMode | '')}
            >
              {WORK_MODES.map((mode) => (
                <option key={mode.value} value={mode.value}>
                  {mode.label}
                </option>
              ))}
            </select>
          </label>
          <button
            type="submit"
            className="btn job-search-submit"
            disabled={loading || salaryFloorMissingCurrency}
            title={
              salaryFloorMissingCurrency
                ? 'Choose a currency for the minimum salary filter'
                : undefined
            }
          >
            {loading ? 'Searching...' : 'Search jobs'}
          </button>
        </div>

        <details className="job-search-more">
          <summary>More filters</summary>
          <div className="job-search-more-grid">
            <label className="field">
              <span>Board</span>
              <select
                value={providerDraft}
                onChange={(event) => setProviderDraft(event.target.value as SourcingProvider | '')}
              >
                {PROVIDERS.map((provider) => (
                  <option key={provider.value} value={provider.value}>
                    {provider.label}
                  </option>
                ))}
              </select>
            </label>
            <label className="field">
              <span>Posted</span>
              <select
                value={dateDraft}
                onChange={(event) =>
                  setDateDraft(event.target.value === '' ? '' : Number(event.target.value))
                }
              >
                {DATE_WINDOWS.map((window) => (
                  <option key={window.value} value={window.value}>
                    {window.label}
                  </option>
                ))}
              </select>
            </label>
            <label className="field">
              <span>Pay currency</span>
              <select
                value={currencyDraft}
                onChange={(event) => setCurrencyDraft(event.target.value)}
              >
                <option value="">Any currency</option>
                {SALARY_CURRENCIES.map((currency) => (
                  <option key={currency.value} value={currency.value}>
                    {currency.label}
                  </option>
                ))}
              </select>
            </label>
            <label className="field">
              <span>Minimum pay a year</span>
              <input
                type="number"
                min={0}
                step={1000}
                inputMode="numeric"
                value={minSalaryDraft}
                placeholder={currencyDraft ? `e.g. 60000` : 'Pick a currency first'}
                onChange={(event) => {
                  const raw = event.target.value
                  const parsed = Number(raw)
                  setMinSalaryDraft(
                    raw === '' || !Number.isFinite(parsed) ? '' : Math.max(0, parsed)
                  )
                }}
              />
            </label>
            <label className="sourcing-check">
              <input
                type="checkbox"
                checked={salaryOnlyDraft}
                onChange={(event) => setSalaryOnlyDraft(event.target.checked)}
              />
              <span>Only roles that state pay</span>
            </label>
            <div className="field">
              <span>Reset</span>
              <button type="button" className="btn quiet" onClick={clearFilters}>
                Clear filters
              </button>
            </div>
          </div>
          <p className="meta job-salary-note">
            Minimum pay compares annualised figures in the currency you choose. Hourly is multiplied
            by 2,080, monthly by 12, weekly by 52 and daily by 260. Pelagic does not convert between
            currencies, and a role whose board gives no currency or pay period is not compared.
          </p>
        </details>

        {salaryFloorMissingCurrency && (
          <p className="status info" role="status">
            <span>
              Choose a currency for the minimum pay filter. Pelagic does not convert pay between
              currencies, so a figure on its own cannot be compared.
            </span>
          </p>
        )}
      </form>

      <section className="region-search" aria-labelledby="region-search-title">
        <div className="region-search-head">
          <div>
            <p className="eyebrow">Search by region</p>
            <h2 id="region-search-title">The feed is not US-only.</h2>
          </div>
          <p className="meta">
            Pick an example city to search immediately. Location is a text match on the employer's own
            field, so try a city, a country, or <strong>Remote</strong>. Salaries, currency and work
            authorisation stay as the employer wrote them; Pelagic does not convert or promise them.
          </p>
        </div>
        <div className="region-grid">
          {REGIONS.map((region) => (
            <div className="region" key={region.name}>
              <p className="region-name">{region.name}</p>
              <div className="region-places">
                {region.places.map((place) => (
                  <button
                    type="button"
                    className="region-chip"
                    key={place}
                    onClick={() => searchPlace(place)}
                  >
                    {place}
                  </button>
                ))}
              </div>
            </div>
          ))}
        </div>
      </section>

      <section className="saved-searches" aria-labelledby="saved-searches-title">
        <div className="saved-searches-head">
          <div>
            <p className="eyebrow">Saved searches</p>
            <h2 id="saved-searches-title">Keep the searches worth repeating.</h2>
          </div>
          <p className="meta">
            A saved search keeps the filters, not the results. When the email digest is enabled for
            this deployment, Pelagic sends one email per account and only when a saved search has new
            roles; the search itself stays either way.
          </p>
        </div>

        <form className="saved-search-save" onSubmit={(event) => void saveCurrentSearch(event)}>
          <label className="field">
            <span>Name this search</span>
            <input
              value={savedSearchName}
              maxLength={80}
              placeholder={narrowed ? 'e.g. UK backend roles' : 'e.g. Everything new'}
              onChange={(event) => setSavedSearchName(event.target.value)}
            />
          </label>
          <label className="sourcing-check">
            <input
              type="checkbox"
              checked={savedSearchDigest}
              onChange={(event) => setSavedSearchDigest(event.target.checked)}
            />
            <span>Email me new roles</span>
          </label>
          <button
            type="submit"
            className="btn ghost"
            disabled={savedSearchBusy || salaryFloorMissingCurrency}
          >
            {savedSearchBusy ? 'Saving...' : 'Save this search'}
          </button>
        </form>
        <p className="meta saved-search-note">
          Saving stores what the form currently shows and applies it to the feed.
        </p>

        {savedSearchError && (
          <p className="status error" role="status">
            <span>{savedSearchError}</span>
          </p>
        )}

        {savedSearches.length > 0 && (
          <ul className="saved-search-list">
            {savedSearches.map((search) => (
              <li key={search.id} className="saved-search-row">
                <div className="saved-search-body">
                  <p className="saved-search-name">{search.name}</p>
                  <p className="meta">{describeSavedSearch(search)}</p>
                  <p className="meta">
                    {search.digestEnabled
                      ? search.lastDigestAt
                        ? `Email on · last sent ${formatStamp(search.lastDigestAt)}`
                        : 'Email on · nothing sent yet'
                      : 'Email off · the search is kept'}
                  </p>
                </div>
                <div className="saved-search-actions">
                  <button
                    type="button"
                    className="btn quiet sm"
                    onClick={() => applySavedSearch(search)}
                  >
                    Apply
                  </button>
                  <button
                    type="button"
                    className="btn quiet sm"
                    disabled={savedSearchBusy}
                    onClick={() => void toggleSavedSearchDigest(search)}
                  >
                    {search.digestEnabled ? 'Turn email off' : 'Turn email on'}
                  </button>
                  <button
                    type="button"
                    className="btn quiet sm"
                    disabled={savedSearchBusy}
                    onClick={() => void removeSavedSearch(search)}
                  >
                    Delete
                  </button>
                </div>
              </li>
            ))}
          </ul>
        )}
      </section>

      <div className="job-search-bar">
        <p className="meta">
          {loading ? 'Searching the feed...' : `${total.toLocaleString()} active role${total === 1 ? '' : 's'}`}
          {narrowed ? ' match this search' : ' in the feed'}
          {sourcingStatus ? ` · ${sourcingStatus.remainingUnmatched.toLocaleString()} not scored yet` : ''}
        </p>
        <div className="row">
          <button
            type="button"
            className="btn ghost sm"
            disabled={refreshBusy || !sourcingStatus?.enabled}
            onClick={() => void refreshBoards()}
          >
            {refreshBusy ? 'Reading boards...' : 'Refresh boards'}
          </button>
          <Link className="btn ghost sm" to="/jobs/import">
            Import a list
          </Link>
          <Link className="btn quiet sm" to="/tracker">
            View tracker
          </Link>
        </div>
      </div>

      {lastRefresh && (
        <p className="meta jobs-refresh-note">
          Last refresh {lastRefreshAt ?? 'recorded'} · {lastRefresh.boardsSucceeded}/
          {lastRefresh.boardsAttempted} boards · {lastRefresh.activeJobs.toLocaleString()} active ·{' '}
          {(lastRefresh.durationMs / 1000).toFixed(1)}s
        </p>
      )}

      {status && <NoteLine note={status} />}
      {refreshErrors.length > 0 && (
        <ul className="note-list mb-1">
          {refreshErrors.map((error) => (
            <li key={error}>{error}</li>
          ))}
        </ul>
      )}

      {loadError && (
        <div className="status error" role="status">
          <span>{loadError}</span>
        </div>
      )}

      {!loading && !loadError && items.length === 0 && (
        <div className="empty">
          <h3>{feedEmpty ? 'The job feed is empty.' : 'No jobs match this search.'}</h3>
          <p>
            {feedEmpty
              ? 'Refresh the configured boards to pull in their public postings. The first read can take a little while; later reads reuse the cache.'
              : 'Clear the search or choose a different board, location, or work mode.'}
          </p>
          <div className="row">
            {feedEmpty ? (
              <button
                type="button"
                className="btn"
                disabled={refreshBusy || !sourcingStatus?.enabled}
                onClick={() => void refreshBoards()}
              >
                {refreshBusy ? 'Reading boards...' : 'Refresh boards'}
              </button>
            ) : (
              <button type="button" className="btn ghost" onClick={clearFilters}>
                Clear filters
              </button>
            )}
            <Link className="btn ghost" to="/account#resume">
              Resume on account
            </Link>
          </div>
        </div>
      )}

      {items.length > 0 && (
        <>
          <div className="track-list job-results">
            {items.map((job) => {
              const posted = postedLabel(job.postedAt)
              const salary = formatSalary(job)
              const isOpen = openId === job.id
              const detail = details[job.id]
              const detailError = detailErrors[job.id]
              const meta = [
                job.company,
                job.location ?? 'Location not listed',
                `${job.provider} / ${job.board}`,
                posted ? `posted ${posted}` : null,
              ].filter(Boolean)

              return (
                <div className="track job-result" key={job.id}>
                  <div className="track-main">
                    <p className="meta">{meta.join(' · ')}</p>
                    <h3>{job.title}</h3>
                    <div className="track-meta">
                      {salary && <span className="tag salary">{salary}</span>}
                      <span className="tag">{job.provider}</span>
                      {job.department && <span className="tag">{job.department}</span>}
                      {job.employmentType && <span className="tag">{job.employmentType}</span>}
                      {job.workMode && (
                        <span className="tag">
                          {job.workMode === 'ONSITE' ? 'On-site' : job.workMode.toLowerCase()}
                        </span>
                      )}
                      {job.saved ? (
                        <span className="pill saved">Saved · {job.matchScore ?? '-'}</span>
                      ) : job.matchStatus === 'SKIPPED' ? (
                        <span className="pill archived">
                          Scored {job.matchScore ?? '-'} · passed over
                        </span>
                      ) : job.matchStatus === 'SAVED' ? (
                        <span className="pill archived">Saved earlier · row removed</span>
                      ) : (
                        <span className="tag">Not scored</span>
                      )}
                      {detail?.reportedExpired && (
                        <span className="pill archived">Reported closed</span>
                      )}
                    </div>

                    <div className="track-actions sourcing-actions">
                      <button
                        type="button"
                        className="btn ghost sm"
                        aria-expanded={isOpen}
                        onClick={() => void toggleDetail(job.id)}
                      >
                        {isOpen ? 'Hide details' : 'Details'}
                      </button>
                      <a
                        className="btn quiet sm"
                        href={job.jobUrl}
                        target="_blank"
                        rel="noreferrer noopener"
                      >
                        Open posting
                      </a>
                      {job.saved ? (
                        <Link className="btn ghost sm" to="/tracker">
                          Open tracker
                        </Link>
                      ) : (
                        <button
                          type="button"
                          className="btn sm"
                          disabled={busyId === job.id || matchBusy || !sourcingStatus?.hasResume}
                          title={
                            !sourcingStatus?.hasResume ? 'Add a resume to your account first' : undefined
                          }
                          onClick={() => void saveJob(job)}
                        >
                          {busyId === job.id ? 'Scoring...' : 'Save to tracker'}
                        </button>
                      )}
                    </div>

                    {isOpen && (
                      <div className="sourcing-detail">
                        {detailBusy === job.id && <p className="meta">Loading the posting...</p>}
                        {detailError && (
                          <p className="status error" role="status">
                            <span>{detailError}</span>
                          </p>
                        )}
                        {detail && (
                          <>
                            <p className="sourcing-text">
                              {detail.description || 'The board did not supply a description.'}
                            </p>
                            {detail.job.salaryText && (
                              <p className="meta">Board's pay wording: {detail.job.salaryText}</p>
                            )}
                            {detail.job.salaryPeriod &&
                              detail.job.salaryPeriod !== 'YEAR' &&
                              detail.job.salaryAnnualMin != null && (
                                <p className="meta">
                                  For comparison only, that is about{' '}
                                  {formatMoney(
                                    detail.job.salaryAnnualMin,
                                    detail.job.salaryCurrency
                                  )}{' '}
                                  a year.
                                </p>
                              )}
                            {detail.matchReason && <p className="meta">{detail.matchReason}</p>}
                            {!detail.active && (
                              <p className="meta">
                                This posting is no longer listed by its board. It is kept here as
                                history, not offered to automation.
                              </p>
                            )}
                            {detail.active && (
                              <div className="sourcing-report">
                                {detail.reportedExpired ? (
                                  <>
                                    <p className="meta">
                                      You reported this posting as closed. It is hidden from your
                                      feed and from scoring until you undo it.
                                    </p>
                                    <button
                                      type="button"
                                      className="btn quiet sm"
                                      disabled={reportBusy === job.id}
                                      onClick={() => void setExpiredReport(job, false)}
                                    >
                                      {reportBusy === job.id ? 'Undoing...' : 'Undo report'}
                                    </button>
                                  </>
                                ) : (
                                  <>
                                    <p className="meta">
                                      If the posting has closed, report it. This hides it from your
                                      feed only; Pelagic does not close a posting for anyone else
                                      from one report.
                                    </p>
                                    <button
                                      type="button"
                                      className="btn quiet sm"
                                      disabled={reportBusy === job.id}
                                      onClick={() => void setExpiredReport(job, true)}
                                    >
                                      {reportBusy === job.id ? 'Reporting...' : 'Report as closed'}
                                    </button>
                                  </>
                                )}
                              </div>
                            )}
                          </>
                        )}
                      </div>
                    )}
                  </div>
                </div>
              )
            })}
          </div>

          <div className="row sourcing-more">
            {hasMore ? (
              <button
                type="button"
                className="btn ghost"
                disabled={loadingMore}
                onClick={() => void loadMore()}
              >
                {loadingMore ? 'Loading...' : 'Load more jobs'}
              </button>
            ) : (
              <span className="meta">
                {items.length.toLocaleString()} of {total.toLocaleString()} shown.
              </span>
            )}
          </div>
        </>
      )}

      <section className="panel job-match-panel">
        <div className="panel-head">
          <div>
            <p className="eyebrow">Score a batch</p>
            <h3>Not sure where to start?</h3>
          </div>
          <span className="meta">Scored once, then remembered</span>
        </div>
        <p className="small">
          Scores up to 25 jobs you have not decided about against your current resume. Anything at or
          above the threshold is saved to your tracker with its report. A job below it, or one whose
          title is confidently in a different role family, is remembered as passed over so the next run
          moves on.
        </p>
        <div className="row sourcing-match-row">
          <label className="field sourcing-threshold">
            <span>Minimum score</span>
            <input
              type="number"
              min={0}
              max={100}
              value={minOverall}
              onChange={(event) => {
                const value = Number(event.target.value)
                setMinOverall(Number.isFinite(value) ? Math.max(0, Math.min(100, value)) : 70)
              }}
            />
          </label>
          <label className="sourcing-check">
            <input
              type="checkbox"
              checked={rescoreSkipped}
              onChange={(event) => setRescoreSkipped(event.target.checked)}
            />
            <span>Re-score roles I passed over</span>
          </label>
          <button
            type="button"
            className="btn"
            disabled={matchBusy || !sourcingStatus?.enabled || !sourcingStatus?.hasResume}
            title={!sourcingStatus?.hasResume ? 'Add a resume to your account first' : undefined}
            onClick={() => void matchRoles()}
          >
            {matchBusy ? 'Matching...' : 'Match roles'}
          </button>
        </div>
        <p className="meta sourcing-match-note">
          {minOverall} is the same cutoff the automation engine uses for eligibility. Saved decisions
          are never re-scored by this button.
        </p>
      </section>

      {sourcingStatus && sourcingStatus.boards.length > 0 && (
        <p className="meta jobs-source-note">
          Sources: {sourcingStatus.boards.join(', ')}. The feed is public postings; your decisions and
          tracker rows are private to your account.
        </p>
      )}
    </div>
  )
}
