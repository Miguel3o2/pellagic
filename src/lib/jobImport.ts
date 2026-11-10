/**
 * Parsing for job lists a customer already has.
 *
 * <p>The importer never fetches a job board. It reads a CSV or JSON file the
 * customer selected, maps the columns it recognises, and returns drafts the
 * page can preview before anything is written to the tracker. Keeping this
 * separate from the page makes the column rules easy to test and change without
 * touching the form.
 */

export interface ImportJob {
  jobTitle?: string
  company?: string
  location?: string
  jobUrl?: string
  jobDescription?: string
  easyApply?: boolean
  postedAt?: string
}

export interface ParsedImport {
  jobs: ImportJob[]
  errors: string[]
  duplicates: number
  mode: 'header' | 'columns'
  headers: string[]
}

type Field =
  | 'jobTitle'
  | 'company'
  | 'location'
  | 'jobUrl'
  | 'jobDescription'
  | 'easyApply'
  | 'postedAt'

const FIELDS: Field[] = [
  'jobTitle',
  'company',
  'location',
  'jobUrl',
  'jobDescription',
  'easyApply',
  'postedAt',
]

const ALIASES: Record<Field, string[]> = {
  jobTitle: ['jobtitle', 'title', 'position', 'role', 'job', 'jobposition', 'jobname', 'name'],
  company: ['company', 'companyname', 'organization', 'organisation', 'employer', 'hiringorganization', 'firm'],
  location: ['location', 'joblocation', 'city', 'place', 'workplace', 'address'],
  jobUrl: ['joburl', 'url', 'link', 'joblink', 'applyurl', 'postingurl', 'href', 'jobpostingurl'],
  jobDescription: ['jobdescription', 'description', 'summary', 'details', 'jobsummary', 'content', 'snippet'],
  easyApply: ['easyapply', 'easilyapply', 'easyapplyflag', 'quickapply', 'indeedapply', 'applytype'],
  postedAt: ['postedat', 'posteddate', 'dateposted', 'date', 'postingdate', 'createdat', 'publishedat', 'listedat'],
}

const DEFAULT_COLUMNS: Field[] = [
  'jobTitle',
  'company',
  'location',
  'jobUrl',
  'jobDescription',
  'easyApply',
  'postedAt',
]

const MAX_IMPORT_ROWS = 500

export function normaliseHeader(value: string) {
  return value
    .replace(/^\uFEFF/, '')
    .toLowerCase()
    .replace(/[^a-z0-9]/g, '')
}

function aliasFor(field: Field) {
  return ALIASES[field]
}

function findColumn(headers: string[], field: Field) {
  const aliases = aliasFor(field)
  return headers.findIndex((header) => aliases.includes(normaliseHeader(header)))
}

function detectColumns(headers: string[]) {
  const mapping: Partial<Record<Field, number>> = {}
  for (const field of FIELDS) {
    const index = findColumn(headers, field)
    if (index >= 0) mapping[field] = index
  }
  return mapping
}

function cell(row: string[], index: number | undefined) {
  if (index === undefined) return ''
  return (row[index] ?? '').trim()
}

function clean(value: string) {
  return value.replace(/\s+/g, ' ').trim()
}

/**
 * A small CSV reader rather than a dependency.
 *
 * <p>Job descriptions contain commas, quotes and newlines, so splitting on a
 * comma is not enough. This follows RFC 4180: quoted fields, doubled quotes
 * inside them, and CRLF or LF row endings.
 */
export function parseCsv(text: string): string[][] {
  const source = text.replace(/^\uFEFF/, '')
  const rows: string[][] = []
  let row: string[] = []
  let field = ''
  let quoted = false

  for (let index = 0; index < source.length; index += 1) {
    const character = source[index]
    if (quoted) {
      if (character === '"') {
        if (source[index + 1] === '"') {
          field += '"'
          index += 1
        } else {
          quoted = false
        }
      } else {
        field += character
      }
      continue
    }

    if (character === '"') {
      quoted = true
    } else if (character === ',') {
      row.push(field)
      field = ''
    } else if (character === '\n') {
      row.push(field)
      rows.push(row)
      row = []
      field = ''
    } else if (character !== '\r') {
      field += character
    }
  }

  if (field.length > 0 || row.length > 0) {
    row.push(field)
    rows.push(row)
  }

  return rows.filter((entry) => entry.some((value) => value.trim() !== ''))
}

export function toIsoDate(value: string): string | undefined {
  const text = value.trim()
  if (!text) return undefined
  if (/^\d{4}-\d{2}-\d{2}$/.test(text)) return text

  const slash = text.match(/^(\d{1,2})\/(\d{1,2})\/(\d{4})$/)
  if (slash) {
    const [, month, day, year] = slash
    return `${year}-${month.padStart(2, '0')}-${day.padStart(2, '0')}`
  }

  const parsed = new Date(text)
  if (Number.isNaN(parsed.getTime())) return undefined
  const month = String(parsed.getMonth() + 1).padStart(2, '0')
  const day = String(parsed.getDate()).padStart(2, '0')
  return `${parsed.getFullYear()}-${month}-${day}`
}

function parseEasyApply(value: string | boolean | undefined): boolean | undefined {
  if (typeof value === 'boolean') return value
  if (!value) return undefined
  const text = value.trim().toLowerCase()
  if (!text) return undefined
  if (/(^|\b)(true|yes|y|1|easy apply|easily apply|indeed apply|quick apply)(\b|$)/.test(text)) {
    return true
  }
  if (/(^|\b)(false|no|n|0)(\b|$)/.test(text)) return false
  return undefined
}

function pick(object: Record<string, unknown>, field: Field): unknown {
  const aliases = aliasFor(field)
  for (const [key, value] of Object.entries(object)) {
    if (aliases.includes(normaliseHeader(key))) return value
  }
  return undefined
}

function asText(value: unknown) {
  if (typeof value === 'string') return value
  if (typeof value === 'number' || typeof value === 'boolean') return String(value)
  return ''
}

function dedupeKey(job: ImportJob) {
  if (job.jobUrl) return `url:${job.jobUrl.toLowerCase()}`
  return `role:${(job.jobTitle ?? '').toLowerCase()}|${(job.company ?? '').toLowerCase()}`
}

function finish(jobs: ImportJob[], errors: string[], duplicates: number, mode: ParsedImport['mode'], headers: string[]) {
  return { jobs, errors, duplicates, mode, headers }
}

function validate(job: ImportJob, rowNumber: number, errors: string[]) {
  if (!job.jobTitle && !job.company) {
    errors.push(`Row ${rowNumber}: needs at least a job title or a company.`)
    return false
  }
  return true
}

function fromJson(text: string, sourceName: string): ParsedImport {
  let parsed: unknown
  try {
    parsed = JSON.parse(text)
  } catch {
    throw new Error('That file is not valid JSON. Check the commas and quotes, or upload a CSV instead.')
  }

  const entries = Array.isArray(parsed)
    ? parsed
    : parsed && typeof parsed === 'object' && Array.isArray((parsed as { jobs?: unknown }).jobs)
      ? (parsed as { jobs: unknown[] }).jobs
      : null

  if (!entries) {
    throw new Error('JSON import needs an array of roles, or an object with a "jobs" array.')
  }

  const jobs: ImportJob[] = []
  const errors: string[] = []
  const seen = new Set<string>()
  let duplicates = 0

  entries.slice(0, MAX_IMPORT_ROWS).forEach((entry, index) => {
    if (!entry || typeof entry !== 'object' || Array.isArray(entry)) {
      errors.push(`Row ${index + 1}: expected an object with job fields.`)
      return
    }
    const object = entry as Record<string, unknown>
    const easyValue = pick(object, 'easyApply')
    const job: ImportJob = {
      jobTitle: clean(asText(pick(object, 'jobTitle'))) || undefined,
      company: clean(asText(pick(object, 'company'))) || undefined,
      location: clean(asText(pick(object, 'location'))) || undefined,
      jobUrl: clean(asText(pick(object, 'jobUrl'))) || undefined,
      jobDescription: asText(pick(object, 'jobDescription')).trim() || undefined,
      easyApply: typeof easyValue === 'boolean' ? easyValue : parseEasyApply(asText(easyValue)),
      postedAt: toIsoDate(asText(pick(object, 'postedAt'))),
    }
    if (!validate(job, index + 1, errors)) return
    const key = dedupeKey(job)
    if (seen.has(key)) {
      duplicates += 1
      return
    }
    seen.add(key)
    jobs.push(job)
  })

  if (entries.length > MAX_IMPORT_ROWS) {
    errors.push(`Only the first ${MAX_IMPORT_ROWS} roles were read. Import the rest in another file.`)
  }

  return finish(jobs, errors, duplicates, 'header', [`JSON · ${sourceName}`])
}

function fromCsv(text: string): ParsedImport {
  const rows = parseCsv(text)
  if (rows.length === 0) {
    return finish([], [], 0, 'columns', [])
  }

  const first = rows[0]
  const detected = detectColumns(first)
  const headerMode = Object.keys(detected).length > 0
  const columns: Partial<Record<Field, number>> = headerMode
    ? detected
    : Object.fromEntries(DEFAULT_COLUMNS.map((field, index) => [field, index]))
  const dataRows = headerMode ? rows.slice(1) : rows
  const jobs: ImportJob[] = []
  const errors: string[] = []
  const seen = new Set<string>()
  let duplicates = 0

  dataRows.slice(0, MAX_IMPORT_ROWS).forEach((row, index) => {
    const job: ImportJob = {
      jobTitle: clean(cell(row, columns.jobTitle)) || undefined,
      company: clean(cell(row, columns.company)) || undefined,
      location: clean(cell(row, columns.location)) || undefined,
      jobUrl: clean(cell(row, columns.jobUrl)) || undefined,
      jobDescription: cell(row, columns.jobDescription) || undefined,
      easyApply: parseEasyApply(cell(row, columns.easyApply)),
      postedAt: toIsoDate(cell(row, columns.postedAt)),
    }
    if (!validate(job, index + (headerMode ? 2 : 1), errors)) return
    const key = dedupeKey(job)
    if (seen.has(key)) {
      duplicates += 1
      return
    }
    seen.add(key)
    jobs.push(job)
  })

  if (dataRows.length > MAX_IMPORT_ROWS) {
    errors.push(`Only the first ${MAX_IMPORT_ROWS} roles were read. Import the rest in another file.`)
  }

  return finish(jobs, errors, duplicates, headerMode ? 'header' : 'columns', headerMode ? first : DEFAULT_COLUMNS)
}

/**
 * Read either a CSV or a JSON job list. The file extension is not trusted:
 * a leading `[` or `{` selects JSON, everything else is treated as CSV.
 */
export function parseJobList(text: string, sourceName: string): ParsedImport {
  const trimmed = text.trim()
  if (!trimmed) {
    return finish([], [], 0, 'columns', [])
  }
  if (trimmed.startsWith('[') || trimmed.startsWith('{')) {
    return fromJson(trimmed, sourceName)
  }
  return fromCsv(text)
}
