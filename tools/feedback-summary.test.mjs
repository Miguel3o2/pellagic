// Tests for tools/feedback-summary.mjs.
//
//     node --test tools/feedback-summary.test.mjs
//
// The interesting cases are the ones where a summary could flatter the panel:
// an expired row counted anyway, a term the editor could not have suggested, a
// malformed line silently treated as a rejection, or the two tiers collapsed
// into one rate.

import assert from 'node:assert/strict'
import { spawnSync } from 'node:child_process'
import { mkdtempSync, mkdirSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { dirname, join } from 'node:path'
import { after, test } from 'node:test'
import { fileURLToPath } from 'node:url'

import { formatReport, parseArgs, readFeedback, summarise } from './feedback-summary.mjs'

const here = dirname(fileURLToPath(import.meta.url))
const tool = join(here, 'feedback-summary.mjs')
const scratch = mkdtempSync(join(tmpdir(), 'pelagic-feedback-'))

after(() => rmSync(scratch, { recursive: true, force: true }))

function row(overrides = {}) {
  return {
    feedbackId: 'feedback-1',
    submittedAt: '2026-10-01T10:00:00Z',
    consentSubjectHash: 'a'.repeat(64),
    consentVersion: '2026-10',
    action: 'ACCEPTED',
    keyword: 'Kubernetes',
    tier: 'VERIFIED',
    sampleSize: 25,
    observedLift: 8.0,
    matchedSamples: 12,
    missingSamples: 13,
    jobTitle: 'Senior Machine Learning Engineer',
    jobCompany: 'Northwind',
    jobDomain: 'Search',
    jobSeniority: 'Senior',
    ...overrides,
  }
}

function corpus(name, rowsByMonth) {
  const dir = join(scratch, name)
  for (const [month, rows] of Object.entries(rowsByMonth)) {
    const monthDir = join(dir, month)
    mkdirSync(monthDir, { recursive: true })
    writeFileSync(join(monthDir, 'account-feedback-1.jsonl'), rows.map((r) => JSON.stringify(r)).join('\n') + '\n')
  }
  return dir
}

test('parseArgs defaults to the local backend corpus and one year', () => {
  const options = parseArgs([], {})
  assert.match(options.dir, /java-backend[\\/]data[\\/]training[\\/]resumes$/)
  assert.equal(options.retentionDays, 365)
  assert.equal(options.json, false)
})

test('parseArgs takes the environment and explicit flags', () => {
  const fromEnv = parseArgs([], {
    TRAINING_CORPUS_DIR: './somewhere',
    TRAINING_CORPUS_RETENTION_DAYS: '90',
  })
  assert.equal(fromEnv.dir, join(process.cwd(), 'somewhere'))
  assert.equal(fromEnv.retentionDays, 90)

  const explicit = parseArgs(['--dir', './other', '--retention-days', '30', '--json'], {})
  assert.equal(explicit.dir, join(process.cwd(), 'other'))
  assert.equal(explicit.retentionDays, 30)
  assert.equal(explicit.json, true)
})

test('parseArgs refuses a bad retention window or an unknown flag', () => {
  assert.throws(() => parseArgs(['--retention-days', '0'], {}), /positive number/)
  assert.throws(() => parseArgs(['--retention-days', 'soon'], {}), /positive number/)
  assert.throws(() => parseArgs(['--wat'], {}), /Unknown option/)
  assert.throws(() => parseArgs(['--dir'], {}), /needs a path/)
})

test('readFeedback keeps reviewable rows and skips everything else', () => {
  const dir = corpus('mixed', {
    'suggestion-feedback-2026-10': [
      row(),
      row({ action: 'EDITED', tier: 'SUGGESTED', keyword: 'Terraform', observedLift: null }),
      row({ action: 'MATCHED' }),
      row({ tier: 'OMITTED' }),
      row({ keyword: '   ' }),
      row({ submittedAt: '2024-01-01T00:00:00Z' }),
    ],
    'keyword-observations-2026-10': [row({ keyword: 'NotFeedback' })],
    'resumes-2026-10': [row({ keyword: 'Encrypted' })],
  })

  const read = readFeedback({
    dir,
    retentionDays: 365,
    now: new Date('2026-11-04T12:00:00Z'),
  })

  assert.equal(read.missingDir, false)
  assert.equal(read.filesRead, 1)
  assert.deepEqual(read.rows.map((r) => r.keyword), ['Kubernetes', 'Terraform'])
  assert.equal(read.expiredRows, 1)
  assert.equal(read.skippedLines, 3)
})

test('readFeedback treats a malformed line as unreadable, not as a decision', () => {
  const dir = join(scratch, 'malformed', 'suggestion-feedback-2026-10')
  mkdirSync(dir, { recursive: true })
  writeFileSync(join(dir, 'account-feedback-1.jsonl'), '{"action":"ACCEPTED",\nnot json\n\n')

  const read = readFeedback({ dir: join(scratch, 'malformed'), retentionDays: 365 })
  assert.equal(read.rows.length, 0)
  assert.equal(read.skippedLines, 2)
})

test('readFeedback reports a missing directory instead of throwing', () => {
  const read = readFeedback({ dir: join(scratch, 'does-not-exist'), retentionDays: 365 })
  assert.equal(read.missingDir, true)
  assert.deepEqual(read.rows, [])
})

test('summarise groups by term and tier without merging the two tiers', () => {
  const rows = [
    { ...readRow(row()), action: 'ACCEPTED', tier: 'VERIFIED', keyword: 'Kubernetes' },
    { ...readRow(row()), action: 'ACCEPTED', tier: 'VERIFIED', keyword: 'kubernetes' },
    { ...readRow(row()), action: 'EDITED', tier: 'VERIFIED', keyword: 'Kubernetes' },
    { ...readRow(row()), action: 'REJECTED', tier: 'SUGGESTED', keyword: 'Kubernetes' },
    { ...readRow(row()), action: 'REJECTED', tier: 'SUGGESTED', keyword: 'Terraform', account: 'b'.repeat(64) },
  ]

  const summary = summarise(rows)
  assert.equal(summary.totals.decisions, 5)
  assert.equal(summary.totals.accepted, 2)
  assert.equal(summary.totals.edited, 1)
  assert.equal(summary.totals.rejected, 2)

  const verified = summary.keywords.find((r) => r.tier === 'VERIFIED' && r.keyword.toLowerCase() === 'kubernetes')
  assert.equal(verified.decisions, 3)
  assert.equal(verified.accounts, 1)
  assert.equal(verified.acceptRate, 2 / 3)
  assert.equal(verified.editRate, 1 / 3)
  assert.equal(verified.rejectRate, 0)

  const suggested = summary.keywords.find((r) => r.tier === 'SUGGESTED' && r.keyword === 'Kubernetes')
  assert.equal(suggested.decisions, 1)
  assert.equal(suggested.rejectRate, 1)
})

test('summarise reports a median lift only from rows that carried one', () => {
  const rows = [
    { ...readRow(row({ observedLift: 2 })), keyword: 'A' },
    { ...readRow(row({ observedLift: 8 })), keyword: 'A' },
    { ...readRow(row({ observedLift: null, tier: 'SUGGESTED' })), keyword: 'B' },
  ]
  const summary = summarise(rows)
  assert.equal(summary.keywords.find((r) => r.keyword === 'A').medianLift, 5)
  assert.equal(summary.keywords.find((r) => r.keyword === 'B').medianLift, null)
})

test('formatReport says plainly that this is not score-lift evidence', () => {
  const read = readFeedback({
    dir: corpus('formatted', { 'suggestion-feedback-2026-10': [row()] }),
    retentionDays: 365,
    now: new Date('2026-11-04T12:00:00Z'),
  })
  const report = formatReport(summarise(read.rows), {
    dir: '/tmp/corpus',
    retentionDays: 365,
    filesRead: read.filesRead,
    skippedLines: read.skippedLines,
    expiredRows: read.expiredRows,
    missingDir: read.missingDir,
  })

  assert.match(report, /not score-lift evidence/)
  assert.match(report, /Kubernetes/)
  assert.match(report, /accept 100%/)
})

test('formatReport is honest when there is nothing to report', () => {
  const report = formatReport(
    { totals: { decisions: 0, accepted: 0, edited: 0, rejected: 0 }, tiers: [], keywords: [] },
    { dir: '/tmp/corpus', retentionDays: 365, filesRead: 0, skippedLines: 0, expiredRows: 0, missingDir: false }
  )
  assert.match(report, /No feedback rows inside the retention window/)
})

test('the command exits 2 on a bad flag and prints a summary otherwise', () => {
  const bad = spawnSync(process.execPath, [tool, '--wat'], { encoding: 'utf8' })
  assert.equal(bad.status, 2)
  assert.match(bad.stderr, /Unknown option/)

  const dir = corpus('cli', { 'suggestion-feedback-2026-10': [row()] })
  const good = spawnSync(process.execPath, [tool, '--dir', dir, '--json'], { encoding: 'utf8' })
  assert.equal(good.status, 0)
  const parsed = JSON.parse(good.stdout)
  assert.equal(parsed.totals.decisions, 1)
  assert.equal(parsed.keywords[0].keyword, 'Kubernetes')
})

// readFeedback normalises a stored row into the shape summarise consumes. These
// tests build rows directly, so they go through the same normaliser rather than
// duplicating its defaults.
function readRow(stored) {
  return {
    action: stored.action,
    tier: stored.tier,
    keyword: stored.keyword,
    submittedAt: stored.submittedAt,
    account: stored.consentSubjectHash ?? null,
    sampleSize: stored.sampleSize ?? null,
    observedLift: stored.observedLift ?? null,
    matchedSamples: stored.matchedSamples ?? null,
    missingSamples: stored.missingSamples ?? null,
    jobTitle: stored.jobTitle ?? null,
    jobCompany: stored.jobCompany ?? null,
    jobDomain: stored.jobDomain ?? null,
    jobSeniority: stored.jobSeniority ?? null,
  }
}
