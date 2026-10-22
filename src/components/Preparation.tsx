import { useState } from 'react'
import { draftCoverLetter, prepareInterview } from '../lib/api'
import type { CoverLetterDraft, InterviewSheet } from '../lib/api'
import { loadResumeDraft } from '../lib/evaluate'
import type { EvaluationReport } from '../types'

type Busy = 'idle' | 'letter' | 'questions'

/**
 * The two things to do with a finished report: write to the employer, and get
 * ready to be asked about it.
 *
 * Both are assembled on the server from lines the resume already contains, and
 * neither invents anything. That is why neither needs a model provider, and why
 * both work on every account rather than only on the ones that have configured
 * one. Nothing is generated until it is asked for.
 */
export default function Preparation({ report }: { report: EvaluationReport }) {
  const [letter, setLetter] = useState<CoverLetterDraft | null>(null)
  const [letterError, setLetterError] = useState<string | null>(null)
  const [sheet, setSheet] = useState<InterviewSheet | null>(null)
  const [sheetError, setSheetError] = useState<string | null>(null)
  const [busy, setBusy] = useState<Busy>('idle')
  const [copied, setCopied] = useState(false)
  const [copyError, setCopyError] = useState<string | null>(null)

  async function generateLetter() {
    setBusy('letter')
    setLetterError(null)
    try {
      setLetter(await draftCoverLetter({ report, candidateName: signOffName(report) }))
    } catch (error) {
      setLetterError((error as Error).message)
    } finally {
      setBusy('idle')
    }
  }

  async function generateQuestions() {
    setBusy('questions')
    setSheetError(null)
    try {
      setSheet(await prepareInterview(report))
    } catch (error) {
      setSheetError((error as Error).message)
    } finally {
      setBusy('idle')
    }
  }

  async function copyLetter() {
    if (!letter) return
    setCopyError(null)
    try {
      await navigator.clipboard.writeText(letter.letter)
      setCopied(true)
      window.setTimeout(() => setCopied(false), 2000)
    } catch {
      // A browser that will not hand over the clipboard still has a clipboard;
      // the letter is on screen and selectable, so say so rather than nothing.
      setCopyError('Your browser would not let the page use the clipboard. Select the letter and copy it.')
    }
  }

  function downloadLetter() {
    if (!letter) return
    const blob = new Blob([letter.letter], { type: 'text/plain;charset=utf-8' })
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = `${slug(`${report.job.company} ${report.job.title}`)}-cover-letter.txt`
    document.body.appendChild(link)
    link.click()
    document.body.removeChild(link)
    URL.revokeObjectURL(url)
  }

  return (
    <>
      <section className="report-block">
        <p className="meta">Cover letter</p>
        {!letter && (
          <>
            <p>
              A draft assembled from your own report: each requirement the posting states, with the line
              from your resume that answers it. No model writes it and nothing is invented, so it is only
              ever as strong as what the resume already says.
            </p>
            <div className="row">
              <button className="btn" disabled={busy !== 'idle'} onClick={() => void generateLetter()}>
                {busy === 'letter' ? 'Drafting…' : 'Draft a cover letter'}
              </button>
            </div>
            {letterError && (
              <p className="meta" style={{ color: 'var(--bad)' }}>
                {letterError}
              </p>
            )}
          </>
        )}

        {letter && (
          <>
            <pre className="letter">{letter.letter}</pre>

            {letter.omitted.length > 0 && (
              <div className="not-claimed">
                <p className="meta">Deliberately not claimed</p>
                <p>
                  The posting also asks for these, and nothing in your resume answers them. The letter
                  stays silent on purpose — a letter is your argument, not an audit — but decide before
                  you send it whether you can speak to them.
                </p>
                <ul>
                  {letter.omitted.map((requirement) => (
                    <li key={requirement}>{requirement}</li>
                  ))}
                </ul>
              </div>
            )}

            <div className="row" style={{ marginTop: '1rem' }}>
              <button className="btn sm" onClick={() => void copyLetter()}>
                {copied ? 'Copied' : 'Copy the letter'}
              </button>
              <button className="btn ghost sm" onClick={downloadLetter}>
                Download .txt
              </button>
            </div>
            {copyError && (
              <p className="meta" style={{ color: 'var(--bad)', marginTop: '0.6rem' }}>
                {copyError}
              </p>
            )}

            <ul className="note-list spaced">
              {letter.notes.map((note) => (
                <li key={note}>{note}</li>
              ))}
            </ul>
          </>
        )}
      </section>

      <section className="report-block">
        <p className="meta">Interview prep</p>
        {!sheet && (
          <>
            <p>
              The posting's own requirement lines, turned into the questions to be ready for. Each one is
              marked <strong>covered</strong> when a line in your resume already answers it, and{' '}
              <strong>open</strong> when nothing does — which is the half worth rehearsing.
            </p>
            <div className="row">
              <button className="btn" disabled={busy !== 'idle'} onClick={() => void generateQuestions()}>
                {busy === 'questions' ? 'Preparing…' : 'Prepare questions'}
              </button>
            </div>
            {sheetError && (
              <p className="meta" style={{ color: 'var(--bad)' }}>
                {sheetError}
              </p>
            )}
          </>
        )}

        {sheet && (
          <>
            {sheet.questions.length === 0 && (
              <p className="meta">
                This posting has no requirement lines that could be turned into questions. A fuller posting
                gives better questions.
              </p>
            )}

            {sheet.questions.map((question, index) => (
              <article className="question" key={`${index}-${question.requirement}`}>
                <div className="question-head">
                  <span className={`pill ${question.readiness}`}>
                    {question.readiness === 'covered' ? 'Covered' : 'Open'}
                  </span>
                </div>
                <div className="question-source">
                  <p className="meta">The posting asks</p>
                  <div className="mono-block">{question.requirement}</div>
                </div>
                <p className="question-text">{question.question}</p>
                {question.evidence ? (
                  <div className="question-source">
                    <p className="meta">Your resume answers</p>
                    <div className="mono-block">{question.evidence}</div>
                  </div>
                ) : (
                  <p className="check-fail">Nothing in your resume answers this.</p>
                )}
                <p className="meta">{question.note}</p>
              </article>
            ))}

            <ul className="note-list spaced">
              {sheet.notes.map((note) => (
                <li key={note}>{note}</li>
              ))}
            </ul>
          </>
        )}
      </section>
    </>
  )
}

/**
 * The name to sign with, taken from the person's own material rather than made
 * up: the first line of the resume draft when that line looks like a name, and
 * otherwise their resume's file name. When neither works it returns nothing and
 * the letter shows a visible fill-in, which is better than a plausible-looking
 * wrong name.
 */
function signOffName(report: EvaluationReport): string | undefined {
  const draftLine = (loadResumeDraft()?.text ?? '')
    .split('\n')
    .map((line) => line.trim())
    .find((line) => line.length > 1)
  const fromDraft = plausibleName(draftLine)
  if (fromDraft) return fromDraft

  const fromFile = plausibleName(
    report.resumeName.replace(/\.[^.]+$/, '').replace(/[_\-.]+/g, ' ')
  )
  return fromFile ? titleCase(fromFile) : undefined
}

const GENERIC_FILE_NAMES = new Set(['resume', 'cv', 'my resume', 'my cv', 'edited resume', 'resume final'])

function plausibleName(value: string | undefined): string | undefined {
  const trimmed = (value ?? '').trim()
  if (!trimmed || trimmed.length > 48) return undefined
  if (GENERIC_FILE_NAMES.has(trimmed.toLowerCase())) return undefined
  // A name is a handful of letters. Anything with a digit, an address or a job
  // title in it is a different first line, and guessing from it would be worse
  // than leaving the sign-off for the person to fill in.
  if (/[@\d]/.test(trimmed)) return undefined
  if (!/^[A-Za-z'’.\- ]+$/.test(trimmed)) return undefined
  if (trimmed.split(/\s+/).length > 4) return undefined
  return trimmed
}

function titleCase(value: string): string {
  return value
    .split(/\s+/)
    .filter(Boolean)
    .map((word) => word[0].toUpperCase() + word.slice(1).toLowerCase())
    .join(' ')
}

function slug(value: string): string {
  return (
    value
      .toLowerCase()
      .replace(/[^a-z0-9]+/g, '-')
      .replace(/^-+|-+$/g, '')
      .slice(0, 60) || 'pelagic'
  )
}
