// Summarises the de-identified AI suggestion feedback stream.
//
// After an AI edit, the panel can ask whether the person accepted, rejected or
// changed each VERIFIED or SUGGESTED term. Those rows live in
// `suggestion-feedback-YYYY-MM/*.jsonl` under TRAINING_CORPUS_DIR. This tool
// reads them and prints what people did with each term, so the panel can be
// judged on its own evidence instead of a hunch.
//
//     node tools/feedback-summary.mjs
//     node tools/feedback-summary.mjs --dir <path> --retention-days 90
//     node tools/feedback-summary.mjs --json
//
// What this is not: a score-lift input. Accepting a suggestion is not proof that
// the term improves a match, and nothing here is read by
// KeywordEffectivenessService or by ml/. The output is advisory evidence about
// the panel, and the deterministic score and evidence gate stay authoritative.
//
// It reads only `suggestion-feedback-*` directories. It never opens `resumes-*`,
// which hold encrypted resume text, and it writes nothing: stdout is the whole
// output. Rows outside the retention window, malformed lines and rows for a tier
// the editor could not have suggested are counted and skipped rather than
// guessed at.

import { existsSync, readdirSync, readFileSync, statSync } from 'node:fs'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'

const here = dirname(fileURLToPath(import.meta.url))
const root = resolve(here, '..')

export const ACTIONS = ['ACCEPTED', 'EDITED', 'REJECTED']
export const TIERS = ['VERIFIED', 'SUGGESTED']

const FEEDBACK_DIR = /^suggestion-feedback-(\d{4})-(\d{2})$/

/**
 * Parses the command line. Kept separate from the work so the tool can be
 * tested without touching a filesystem.
 *
 * `--dir` and `TRAINING_CORPUS_DIR` are taken literally. With neither set, the
 * local backend default (`java-backend/data/training/resumes`) is used, because
 * that is where `.\mvnw.cmd spring-boot:run` writes from this repository.
 */
export function parseArgs(argv, env = process.env) {
  const options = {
    dir: env.TRAINING_CORPUS_DIR || join(root, 'java-backend', 'data', 'training', 'resumes'),
    retentionDays: Number(env.TRAINING_CORPUS_RETENTION_DAYS) || 365,
    json: false,
    help: false,
  }

  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i]
    if (arg === '--json') {
      options.json = true
    } else if (arg === '--help' || arg === '-h') {
      options.help = true
    } else if (arg === '--dir') {
      const value = argv[++i]
      if (!value) throw new Error('--dir needs a path')
      options.dir = value
    } else if (arg.startsWith('--dir=')) {
      options.dir = arg.slice('--dir='.length)
    } else if (arg === '--retention-days') {
      const value = Number(argv[++i])
      if (!Number.isFinite(value) || value < 1) {
        throw new Error('--retention-days needs a positive number')
      }
      options.retentionDays = value
    } else if (arg.startsWith('--retention-days=')) {
      const value = Number(arg.slice('--retention-days='.length))
      if (!Number.isFinite(value) || value < 1) {
        throw new Error('--retention-days needs a positive number')
      }
      options.retentionDays = value
    } else {
      throw new Error(`Unknown option: ${arg}`)
    }
  }

  options.dir = resolve(options.dir)
  return options
}

/**
 * Reads every feedback row inside the retention window.
 *
 * A row is accepted only when it has a known action, a non-empty keyword, a
 * reviewable tier and a parseable `submittedAt` newer than the cutoff. That is
 * the same shape the writer enforces, so a hand-edited or truncated file cannot
 * turn into a decision the product never recorded.
 */
export function readFeedback({ dir, retentionDays, now = new Date() }) {
  const cutoff = new Date(now.getTime() - retentionDays * 24 * 60 * 60 * 1000)
  const result = { rows: [], filesRead: 0, skippedLines: 0, expiredRows: 0, missingDir: false }

  if (!existsSync(dir) || !statSync(dir).isDirectory()) {
    result.missingDir = true
    return result
  }

  const months = readdirSync(dir, { withFileTypes: true })
    .filter((entry) => entry.isDirectory() && FEEDBACK_DIR.test(entry.name))
    .map((entry) => entry.name)
    .sort()

  for (const month of months) {
    const monthDir = join(dir, month)
    const files = readdirSync(monthDir, { withFileTypes: true })
      .filter((entry) => entry.isFile() && entry.name.endsWith('.jsonl'))
      .map((entry) => entry.name)
      .sort()

    for (const name of files) {
      const path = join(monthDir, name)
      result.filesRead++
      let text
      try {
        text = readFileSync(path, 'utf8')
      } catch {
        result.skippedLines++
        continue
      }

      for (const raw of text.split(/\r?\n/)) {
        const line = raw.trim()
        if (!line) continue
        let row
        try {
          row = JSON.parse(line)
        } catch {
          result.skippedLines++
          continue
        }

        if (!ACTIONS.includes(row.action) || !TIERS.includes(row.tier)
            || typeof row.keyword !== 'string' || !row.keyword.trim()) {
          result.skippedLines++
          continue
        }

        const submitted = Date.parse(row.submittedAt)
        if (!Number.isFinite(submitted)) {
          result.skippedLines++
          continue
        }
        if (submitted < cutoff.getTime()) {
          result.expiredRows++
          continue
        }

        result.rows.push({
          action: row.action,
          tier: row.tier,
          keyword: row.keyword.trim(),
          submittedAt: row.submittedAt,
          account: typeof row.consentSubjectHash === 'string' ? row.consentSubjectHash : null,
          sampleSize: Number.isFinite(row.sampleSize) ? row.sampleSize : null,
          observedLift: Number.isFinite(row.observedLift) ? row.observedLift : null,
          matchedSamples: Number.isFinite(row.matchedSamples) ? row.matchedSamples : null,
          missingSamples: Number.isFinite(row.missingSamples) ? row.missingSamples : null,
          jobTitle: row.jobTitle ?? null,
          jobCompany: row.jobCompany ?? null,
          jobDomain: row.jobDomain ?? null,
          jobSeniority: row.jobSeniority ?? null,
        })
      }
    }
  }

  return result
}

function median(values) {
  if (values.length === 0) return null
  const sorted = [...values].sort((a, b) => a - b)
  const middle = Math.floor(sorted.length / 2)
  return sorted.length % 2 === 0
    ? (sorted[middle - 1] + sorted[middle]) / 2
    : sorted[middle]
}

function rate(part, total) {
  return total === 0 ? 0 : part / total
}

/**
 * Groups the decisions by term and tier.
 *
 * The same term can arrive in different casing from different postings, so the
 * group key is lowercased; the newest spelling is the one displayed. A term can
 * also be VERIFIED in one row and SUGGESTED in another, which is a real change in
 * the evidence behind it, so tier is part of the key rather than collapsed away.
 */
export function summarise(rows) {
  const totals = { decisions: rows.length, accepted: 0, edited: 0, rejected: 0 }
  const tiers = new Map(TIERS.map((tier) => [tier, { tier, decisions: 0, accepted: 0, edited: 0, rejected: 0 }]))
  const keywords = new Map()

  for (const row of rows) {
    const action = row.action.toLowerCase()
    totals[action]++

    const tier = tiers.get(row.tier)
    tier.decisions++
    tier[action]++

    const key = `${row.tier}\u0000${row.keyword.toLowerCase()}`
    let group = keywords.get(key)
    if (!group) {
      group = {
        keyword: row.keyword,
        tier: row.tier,
        decisions: 0,
        accepted: 0,
        edited: 0,
        rejected: 0,
        accounts: new Set(),
        sampleSizes: [],
        lifts: [],
        firstSeen: row.submittedAt,
        lastSeen: row.submittedAt,
      }
      keywords.set(key, group)
    }

    group.decisions++
    group[action]++
    if (row.account) group.accounts.add(row.account)
    if (row.sampleSize !== null) group.sampleSizes.push(row.sampleSize)
    if (row.observedLift !== null) group.lifts.push(row.observedLift)
    if (row.submittedAt < group.firstSeen) group.firstSeen = row.submittedAt
    if (row.submittedAt > group.lastSeen) group.lastSeen = row.submittedAt
  }

  const keywordRows = [...keywords.values()]
    .map((group) => ({
      keyword: group.keyword,
      tier: group.tier,
      decisions: group.decisions,
      accepted: group.accepted,
      edited: group.edited,
      rejected: group.rejected,
      acceptRate: rate(group.accepted, group.decisions),
      editRate: rate(group.edited, group.decisions),
      rejectRate: rate(group.rejected, group.decisions),
      accounts: group.accounts.size,
      minSampleSize: group.sampleSizes.length ? Math.min(...group.sampleSizes) : null,
      maxSampleSize: group.sampleSizes.length ? Math.max(...group.sampleSizes) : null,
      medianLift: median(group.lifts),
      firstSeen: group.firstSeen,
      lastSeen: group.lastSeen,
    }))
    .sort((a, b) => b.decisions - a.decisions || a.keyword.localeCompare(b.keyword))

  return { totals, tiers: [...tiers.values()], keywords: keywordRows }
}

function percent(value) {
  return `${(value * 100).toFixed(0)}%`
}

function sampleRange(row) {
  if (row.minSampleSize === null) return '-'
  return row.minSampleSize === row.maxSampleSize
    ? String(row.minSampleSize)
    : `${row.minSampleSize}-${row.maxSampleSize}`
}

function pad(value, width) {
  return String(value).padEnd(width)
}

export function formatReport(summary, meta) {
  const lines = []
  lines.push('AI suggestion feedback')
  lines.push('')
  lines.push(`Corpus: ${meta.dir}`)
  lines.push(`Retention: ${meta.retentionDays} days`)
  lines.push(`Files read: ${meta.filesRead}`)
  lines.push('')
  lines.push('This is feedback about the suggestions, not score-lift evidence. Accepting a')
  lines.push('suggestion does not mean the term improves a match, and these rows are never')
  lines.push('read by the keyword effectiveness gate.')
  lines.push('')

  if (meta.missingDir) {
    lines.push('No corpus directory found. Set TRAINING_CORPUS_DIR or pass --dir.')
    return lines.join('\n')
  }
  if (summary.totals.decisions === 0) {
    lines.push('No feedback rows inside the retention window.')
    if (meta.skippedLines > 0 || meta.expiredRows > 0) {
      lines.push(`Skipped ${meta.skippedLines} unreadable row(s) and ${meta.expiredRows} expired row(s).`)
    }
    return lines.join('\n')
  }

  lines.push(`Decisions: ${summary.totals.decisions} across ${summary.keywords.length} term/tier pair(s)`)
  for (const tier of summary.tiers) {
    if (tier.decisions === 0) continue
    lines.push(
      `  ${pad(tier.tier, 10)} ${pad(tier.decisions, 5)} decisions  `
      + `accept ${percent(rate(tier.accepted, tier.decisions))}  `
      + `edit ${percent(rate(tier.edited, tier.decisions))}  `
      + `reject ${percent(rate(tier.rejected, tier.decisions))}`
    )
  }
  lines.push('')
  lines.push(
    `${pad('Keyword', 28)} ${pad('Tier', 10)} ${pad('Dec', 5)} ${pad('Accept', 7)} `
    + `${pad('Edit', 6)} ${pad('Reject', 7)} ${pad('Accts', 6)} ${pad('Samples', 9)} Lift`
  )
  for (const row of summary.keywords) {
    lines.push(
      `${pad(row.keyword, 28)} ${pad(row.tier, 10)} ${pad(row.decisions, 5)} `
      + `${pad(percent(row.acceptRate), 7)} ${pad(percent(row.editRate), 6)} `
      + `${pad(percent(row.rejectRate), 7)} ${pad(row.accounts, 6)} `
      + `${pad(sampleRange(row), 9)} ${row.medianLift === null ? '-' : row.medianLift.toFixed(1)}`
    )
  }

  if (meta.skippedLines > 0 || meta.expiredRows > 0) {
    lines.push('')
    lines.push(`Skipped ${meta.skippedLines} unreadable row(s) and ${meta.expiredRows} expired row(s).`)
  }
  return lines.join('\n')
}

function main() {
  let options
  try {
    options = parseArgs(process.argv.slice(2))
  } catch (error) {
    console.error(error.message)
    console.error('Usage: node tools/feedback-summary.mjs [--dir <path>] [--retention-days N] [--json]')
    process.exit(2)
  }

  if (options.help) {
    console.log('Usage: node tools/feedback-summary.mjs [--dir <path>] [--retention-days N] [--json]')
    console.log('')
    console.log('Reads suggestion-feedback-YYYY-MM/*.jsonl and prints accept/edit/reject')
    console.log('rates per keyword and tier. Advisory only: never score-lift evidence.')
    return
  }

  const read = readFeedback(options)
  const summary = summarise(read.rows)
  const meta = {
    dir: options.dir,
    retentionDays: options.retentionDays,
    filesRead: read.filesRead,
    skippedLines: read.skippedLines,
    expiredRows: read.expiredRows,
    missingDir: read.missingDir,
  }

  if (options.json) {
    console.log(JSON.stringify({ generatedAt: new Date().toISOString(), ...meta, ...summary }, null, 2))
    return
  }
  console.log(formatReport(summary, meta))
}

if (process.argv[1] && import.meta.url === pathToFileURL(resolve(process.argv[1])).href) {
  main()
}
