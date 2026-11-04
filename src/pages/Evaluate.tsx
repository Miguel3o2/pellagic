import { useEffect, useMemo, useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { JOBS, SAMPLE_RESUME, getJob } from '../data/jobs'
import {
  evaluateResume as evaluateResumeAPI,
  evaluateResumeWithFile,
  extractTextFromFile,
  editResumeWithAI,
  autoEditResume,
  generatePDF,
  generateDOCX,
  getConfig,
  getImprovementSuggestions,
  recordSuggestionFeedback,
} from '../lib/api'
import {
  saveReport,
  saveResumeDraft,
  loadResumeDraft,
  loadPendingJob,
  clearPendingJob,
} from '../lib/evaluate'
import type {
  AppConfig,
  EditorRecommendation,
  SuggestionFeedbackAction,
} from '../lib/api'
import type { KeywordHit, ResumeEditResult } from '../types'
import { track } from '../lib/analytics'

const STAGES = [
  'Normalizing resume & posting',
  'Ontology match on skills / stack',
  'Tenure, seniority, domain heuristics',
  'ATS parse checks & action list',
]

const CHANGE_LABEL: Record<string, string> = {
  'add-term': 'Added term',
  canonicalize: 'Wording',
  reorder: 'Order',
  'ats-fix': 'ATS fix',
}

const CHANGE_TONE: Record<string, string> = {
  'add-term': '#1f9d6b',
  canonicalize: '#0f6280',
  reorder: '#325873',
  'ats-fix': '#b07324',
}

type Status = { kind: 'error' | 'ok' | 'info'; text: string }

export default function Evaluate() {
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const initialJob = useMemo(() => getJob(params.get('job')), [params])

  // A posting handed over by the tracker. Only when the URL did not name a
  // library role itself — an explicit link wins over a stale handover.
  const [pendingJob] = useState(() => (params.get('job') ? null : loadPendingJob()))

  const [jobId, setJobId] = useState(initialJob.id)
  const [resumeName, setResumeName] = useState(() => loadResumeDraft()?.name ?? 'priya-raman.txt')
  const [resumeText, setResumeText] = useState(() => loadResumeDraft()?.text ?? SAMPLE_RESUME)
  const [editedResume, setEditedResume] = useState('')
  const [aiDraft, setAiDraft] = useState('')
  const [aiFallback, setAiFallback] = useState<string | null>(null)
  const [aiRecommendations, setAiRecommendations] = useState<EditorRecommendation[]>([])
  const [feedbackConsent, setFeedbackConsent] = useState(false)
  const [resumeFile, setResumeFile] = useState<File | null>(null)
  const [customJd, setCustomJd] = useState(pendingJob !== null)
  const [jobDraft, setJobDraft] = useState(pendingJob ?? initialJob)
  const [running, setRunning] = useState(false)
  const [aiEditing, setAiEditing] = useState(false)
  const [autoEditing, setAutoEditing] = useState(false)
  const [autoResult, setAutoResult] = useState<ResumeEditResult | null>(null)
  const [showSuggestions, setShowSuggestions] = useState(false)
  const [suggestions, setSuggestions] = useState('')
  const [stage, setStage] = useState(-1)
  const [status, setStatus] = useState<Status | null>(null)
  const [aiReady, setAiReady] = useState(false)
  const [trainingCorpus, setTrainingCorpus] = useState<AppConfig['trainingCorpus']>({
    enabled: false,
    retentionDays: 365,
    consentVersion: '2026-10-30',
    minSamples: 20,
    minGroup: 5,
    minLift: 3,
  })
  const [consentToTraining, setConsentToTraining] = useState(false)

  // The AI buttons are only worth offering when a model provider is behind
  // them. Ask once and stay honest: no provider, no enabled button. The same
  // call says whether encrypted corpus storage is actually configured, so the
  // consent checkbox never promises something the backend cannot do.
  useEffect(() => {
    let active = true
    void getConfig().then((config) => {
      if (active) {
        setAiReady(config.aiEditor)
        setTrainingCorpus(config.trainingCorpus)
      }
    })
    return () => {
      active = false
    }
  }, [])

  // The handover is one-shot: it has been read into state above, so the stored
  // copy goes now, or a later visit would silently reuse it.
  useEffect(() => {
    if (pendingJob) clearPendingJob()
  }, [pendingJob])

  const selected = JOBS.find((j) => j.id === jobId) ?? jobDraft
  const hasResume = Boolean((editedResume || resumeText).trim()) || Boolean(resumeFile)

  async function onFile(file: File) {
    setStatus(null)
    setResumeName(file.name)
    setResumeFile(file)

    const extension = file.name.split('.').pop()?.toLowerCase()

    if (extension === 'pdf' || extension === 'docx' || extension === 'doc') {
      try {
        const extractedText = await extractTextFromFile(file)
        setResumeText(extractedText)
      } catch (error) {
        console.error('Error extracting text:', error)
        setStatus({ kind: 'error', text: 'Could not read that file. Try a different format, or paste the text below.' })
        setResumeText('')
      }
    } else {
      const reader = new FileReader()
      reader.onload = () => setResumeText(String(reader.result ?? ''))
      reader.readAsText(file)
    }
  }

  function pickJob(id: string) {
    setJobId(id)
    setCustomJd(false)
    setJobDraft(getJob(id))
  }

  function resolveJob() {
    return customJd
      ? {
          ...jobDraft,
          id: 'custom-role',
          company: jobDraft.company || 'Custom company',
          title: jobDraft.title || 'Pasted role',
        }
      : selected
  }

  async function run() {
    setStatus(null)
    const textToUse = editedResume || resumeText
    if (!textToUse.trim() && !resumeFile) {
      setStatus({ kind: 'error', text: 'Add a resume before running an evaluation.' })
      return
    }
    if (!jobDraft.description.trim()) {
      setStatus({ kind: 'error', text: 'Add a job description before running an evaluation.' })
      return
    }
    const consent = trainingCorpus.enabled && consentToTraining
    track('evaluation_started', {
      has_file: Boolean(resumeFile),
      custom_job: customJd,
      consent_to_corpus: consent,
    })
    setRunning(true)
    for (let i = 0; i < STAGES.length; i += 1) {
      setStage(i)
      await new Promise((r) => setTimeout(r, 420))
    }
    try {
      const job = resolveJob()
      let report
      if (resumeFile) {
        report = await evaluateResumeWithFile({
          resumeFile,
          resumeName,
          job,
          consentToTraining: consent,
        })
      } else {
        report = await evaluateResumeAPI({
          resumeText: textToUse,
          resumeName,
          job,
          consentToTraining: consent,
        })
      }
      saveResumeDraft(textToUse, resumeName)
      saveReport(report)
      track('evaluation_completed', {
        overall: report.overall,
        verdict: report.verdict,
        has_file: Boolean(resumeFile),
        consent_to_corpus: consent,
      })
      // Consent is per submission, not a sticky setting. A second run with a
      // different resume must be opted in again.
      setConsentToTraining(false)
      navigate('/report')
    } catch (error) {
      console.error('Evaluation failed:', error)
      track('evaluation_failed')
      setStatus({ kind: 'error', text: 'Evaluation failed. Check that the backend server is running, then try again.' })
      setRunning(false)
    }
  }

  async function handleAIEdit() {
    if (!resumeText.trim() || !jobDraft.description.trim()) {
      setStatus({ kind: 'error', text: 'The AI editor needs both a resume and a job description.' })
      return
    }

    setStatus(null)
    track('resume_edit_started', { mode: 'ai' })
    setAiEditing(true)
    setAiFallback(null)
    setAiRecommendations([])
    setAiDraft('')
    setFeedbackConsent(false)
    try {
      const job = resolveJob()
      // This is a re-evaluation for the editor, not another submission: do not
      // write a second copy of the same resume into the training corpus.
      const report = await evaluateResumeAPI({
        resumeText,
        resumeName,
        job,
        consentToTraining: false,
      })

      const missingSkills = report.keywords
        .filter((k: KeywordHit) => k.status === 'missing')
        .map((k: KeywordHit) => k.term)
      // PARTIAL means a family cousin is present. That adjacent evidence is
      // what lets the editor suggest a cold-start term without inventing one.
      const partialSkills = report.keywords
        .filter((k: KeywordHit) => k.status === 'partial')
        .map((k: KeywordHit) => k.term)

      if (missingSkills.length + partialSkills.length === 0) {
        setStatus({ kind: 'ok', text: 'No gaps or related terms found — the resume already covers the posting well.' })
        setAiEditing(false)
        return
      }

      const edited = await editResumeWithAI({
        originalResume: resumeText,
        resumeName,
        missingSkills,
        partialSkills,
        jobDescription: jobDraft.description,
        // The posting, not just its description: if the draft is discarded the
        // server falls back to the automatic editor, which must score against
        // the same job on this page.
        job,
      })

      setAiRecommendations(edited.recommendations ?? [])

      // The backend refuses a draft that rewrites the resume without marking
      // what it changed, and answers with the local editor's work instead. Say
      // so: a panel headed "AI-edited resume" would otherwise be wrong about
      // where its own text came from.
      if (edited.fallback) {
        setAiFallback(edited.note ?? 'The model rewrote parts of the resume without marking them.')
        setStatus({ kind: 'info', text: edited.note ?? 'The model’s draft was discarded.' })
      } else if (edited.note) {
        setStatus({ kind: 'info', text: edited.note })
      }

      setEditedResume(edited.editedResume)
      setAiDraft(edited.editedResume)
      track('resume_edit_completed', {
        mode: edited.fallback
          ? 'ai_fallback'
          : edited.suggestedSkills?.length && !edited.verifiedSkills?.length
            ? 'ai_suggested'
            : 'ai',
        missing_skills: missingSkills.length,
        related_skills: partialSkills.length,
        verified_skills: edited.verifiedSkills?.length ?? 0,
        suggested_skills: edited.suggestedSkills?.length ?? 0,
      })
      setAiEditing(false)
    } catch (error) {
      console.error('AI editing failed:', error)
      track('resume_edit_failed', { mode: 'ai' })
      setStatus({ kind: 'error', text: 'AI editing is unavailable. No model provider is configured on the backend.' })
      setAiEditing(false)
    }
  }

  async function handleAutoEdit() {
    const textToEdit = editedResume || resumeText
    if (!textToEdit.trim() || !jobDraft.description.trim()) {
      setStatus({ kind: 'error', text: 'Auto-edit needs both a resume and a job description.' })
      return
    }

    setStatus(null)
    track('resume_edit_started', { mode: 'auto' })
    setAutoEditing(true)
    try {
      const result = await autoEditResume({
        resumeText: textToEdit,
        resumeName,
        job: resolveJob(),
      })
      setAutoResult(result)
      track('resume_edit_completed', {
        mode: 'auto',
        changes: result.changes.length,
        improvement: result.improvement,
      })
    } catch (error) {
      console.error('Auto-edit failed:', error)
      track('resume_edit_failed', { mode: 'auto' })
      setStatus({ kind: 'error', text: 'Auto-edit failed. Check that the backend server is running, then try again.' })
    } finally {
      setAutoEditing(false)
    }
  }

  async function handleGetSuggestions() {
    if (!resumeText.trim() || !jobDraft.description.trim()) {
      setStatus({ kind: 'error', text: 'Suggestions need both a resume and a job description.' })
      return
    }

    setStatus(null)
    try {
      const suggestionsData = await getImprovementSuggestions(resumeText, jobDraft.description)
      setSuggestions(suggestionsData.suggestions)
      setShowSuggestions(true)
    } catch (error) {
      console.error('Failed to get suggestions:', error)
      setStatus({ kind: 'error', text: 'Suggestions are unavailable. No model provider is configured on the backend.' })
    }
  }

  function download(blob: Blob, filename: string) {
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = filename
    document.body.appendChild(a)
    a.click()
    document.body.removeChild(a)
    URL.revokeObjectURL(url)
  }

  async function handleDownloadPDF() {
    const textToDownload = editedResume || resumeText
    const nameToUse = editedResume
      ? `edited-${resumeName.replace(/\.[^/.]+$/, '')}.pdf`
      : `${resumeName.replace(/\.[^/.]+$/, '')}.pdf`

    try {
      download(await generatePDF(textToDownload, nameToUse), nameToUse)
    } catch (error) {
      console.error('PDF download failed:', error)
      setStatus({ kind: 'error', text: 'PDF export failed. Try again in a moment.' })
    }
  }

  async function handleDownloadDOCX() {
    const textToDownload = editedResume || resumeText
    const nameToUse = `${resumeName.replace(/\.[^/.]+$/, '')}.docx`

    try {
      download(await generateDOCX(textToDownload, nameToUse), nameToUse)
    } catch (error) {
      console.error('DOCX download failed:', error)
      setStatus({ kind: 'error', text: 'DOCX export failed. Try again in a moment.' })
    }
  }

  /**
   * Sends the person's decision to the optional feedback stream. It is
   * fire-and-forget: a feedback outage must never block applying or discarding
   * the resume. No keyword text goes to analytics; the consent-gated backend
   * row is the only place a term is stored.
   */
  async function sendSuggestionFeedback(action: SuggestionFeedbackAction) {
    const suggestions = aiRecommendations.filter(
      (recommendation) =>
        recommendation.tier === 'VERIFIED' || recommendation.tier === 'SUGGESTED'
    )
    if (aiFallback || suggestions.length === 0) return

    const verified = suggestions.filter(
      (recommendation) => recommendation.tier === 'VERIFIED'
    ).length
    const suggested = suggestions.length - verified

    if (!trainingCorpus.enabled || !feedbackConsent) {
      track('suggestion_feedback', {
        action,
        suggestions: suggestions.length,
        verified_suggestions: verified,
        suggested_suggestions: suggested,
        consent_to_corpus: false,
        recorded: false,
      })
      return
    }

    const job = resolveJob()
    try {
      const result = await recordSuggestionFeedback({
        action,
        consentToTraining: true,
        jobTitle: job.title,
        jobCompany: job.company,
        jobDomain: job.domain,
        jobSeniority: job.seniority,
        recommendations: suggestions.map((recommendation) => ({
          keyword: recommendation.keyword,
          tier: recommendation.tier as 'VERIFIED' | 'SUGGESTED',
          sampleSize: recommendation.stats.sampleSize,
          observedLift: recommendation.stats.observedLift,
          matchedSamples: recommendation.stats.matchedSamples,
          missingSamples: recommendation.stats.missingSamples,
        })),
      })
      track('suggestion_feedback', {
        action,
        suggestions: suggestions.length,
        verified_suggestions: verified,
        suggested_suggestions: suggested,
        consent_to_corpus: true,
        recorded: result.recorded,
      })
    } catch (error) {
      console.error('Suggestion feedback failed:', error)
      track('suggestion_feedback_failed', { action })
    }
  }

  function useEditedResume() {
    const action: SuggestionFeedbackAction =
      aiDraft && editedResume !== aiDraft ? 'EDITED' : 'ACCEPTED'
    void sendSuggestionFeedback(action)
    setResumeText(editedResume)
    setEditedResume('')
    setAiDraft('')
    setAiFallback(null)
    setAiRecommendations([])
    setFeedbackConsent(false)
    setResumeFile(null)
  }

  function handleResumeChange(value: string) {
    if (resumeFile) setResumeFile(null)
    if (editedResume) {
      setEditedResume(value)
    } else {
      setResumeText(value)
    }
  }

  function resetSample() {
    setResumeText(SAMPLE_RESUME)
    setResumeName('priya-raman.txt')
    setResumeFile(null)
    setEditedResume('')
    setAiDraft('')
    setAiFallback(null)
    setAiRecommendations([])
    setFeedbackConsent(false)
    setAutoResult(null)
    setShowSuggestions(false)
    setStatus(null)
  }

  const visibleAiRecommendations = aiRecommendations.filter(
    (recommendation) => recommendation.tier === 'VERIFIED' || recommendation.tier === 'SUGGESTED'
  )
  const aiVerifiedCount = visibleAiRecommendations.filter(
    (recommendation) => recommendation.tier === 'VERIFIED'
  ).length
  const aiSuggestedCount = visibleAiRecommendations.filter(
    (recommendation) => recommendation.tier === 'SUGGESTED'
  ).length
  const aiOnlySuggested = aiSuggestedCount > 0 && aiVerifiedCount === 0

  return (
    <div className="page">
      <div className="page-head">
        <p className="eyebrow">Workspace</p>
        <h1>Evaluate a posting.</h1>
        <p className="lede">
          Paste a resume, or drop a .txt / .md / .pdf / .docx. Pick a role from the library or paste your own
          description. Nothing is scored until you run it.
        </p>
      </div>

      <div className="split">
        <div className="field">
          <span>Resume</span>
          <label className="drop">
            <div>
              <strong>{resumeName}</strong>
              <div className="meta">Drop .txt / .md / .pdf / .docx</div>
            </div>
            <input
              type="file"
              accept=".txt,.md,.text,.pdf,.docx"
              hidden
              onChange={(e) => {
                const file = e.target.files?.[0]
                if (file) void onFile(file)
              }}
            />
            <span className="btn ghost sm">Upload</span>
          </label>
          <textarea
            value={editedResume || resumeText}
            onChange={(e) => handleResumeChange(e.target.value)}
            spellCheck={false}
            className={editedResume ? 'edited-mark' : undefined}
          />
        </div>

        <div>
          <div className="field">
            <span>Job posting</span>
            <select
              value={customJd ? 'custom' : jobId}
              onChange={(e) => {
                if (e.target.value === 'custom') {
                  setCustomJd(true)
                  setJobDraft({
                    ...jobDraft,
                    id: 'custom-role',
                    company: 'Your company',
                    title: 'Pasted role',
                    description: '',
                  })
                } else {
                  pickJob(e.target.value)
                }
              }}
            >
              {JOBS.map((job) => (
                <option key={job.id} value={job.id}>
                  {job.company} — {job.title}
                </option>
              ))}
              <option value="custom">Paste my own description</option>
            </select>
            {pendingJob && (
              <span className="field-hint">
                Loaded from your tracker. Scoring it attaches the result to the saved role.
              </span>
            )}
          </div>

          {customJd ? (
            <div className="grid-2" style={{ margin: '0.8rem 0' }}>
              <label className="field">
                <span>Company</span>
                <input
                  value={jobDraft.company}
                  onChange={(e) => setJobDraft({ ...jobDraft, company: e.target.value })}
                />
              </label>
              <label className="field">
                <span>Title</span>
                <input
                  value={jobDraft.title}
                  onChange={(e) => setJobDraft({ ...jobDraft, title: e.target.value })}
                />
              </label>
            </div>
          ) : (
            <p className="meta" style={{ margin: '0.7rem 0 0.9rem' }}>
              {selected.location} · {selected.salary} · {selected.posted}
            </p>
          )}

          <label className="field">
            <span>Description</span>
            <textarea
              value={customJd ? jobDraft.description : selected.description}
              onChange={(e) => {
                setCustomJd(true)
                setJobDraft({ ...selected, ...jobDraft, description: e.target.value })
              }}
              spellCheck={false}
            />
          </label>
        </div>
      </div>

      {trainingCorpus.enabled && (
        <label className="consent-row">
          <input
            type="checkbox"
            checked={consentToTraining}
            onChange={(e) => setConsentToTraining(e.target.checked)}
          />
          <span>
            <strong>Store this resume to improve keyword evidence.</strong> Optional. If you tick
            this, the resume text is encrypted at rest and kept for up to {trainingCorpus.retentionDays}{' '}
            days. De-identified keyword observations are used to measure which terms are associated
            with better scores. A term is verified only after at least {trainingCorpus.minSamples}{' '}
            samples, at least {trainingCorpus.minGroup} matched and {trainingCorpus.minGroup} missing
            examples, and a measured lift of {trainingCorpus.minLift} points. Before that, the AI
            editor may offer an experimental suggestion only when your resume already has related
            evidence; suggestions do not change the match score. You can evaluate without ticking
            this.
            <span className="meta"> Consent {trainingCorpus.consentVersion}.</span>
          </span>
        </label>
      )}

      <div className="toolbar">
        <button className="btn" disabled={running} onClick={() => void run()}>
          {running ? 'Scoring…' : 'Run evaluation'}
        </button>
        <button
          className="btn ghost"
          disabled={autoEditing}
          onClick={() => void handleAutoEdit()}
        >
          {autoEditing ? 'Auto-editing…' : 'Auto-edit to match'}
        </button>
        <button
          className="btn ghost"
          disabled={aiEditing || !aiReady}
          title={aiReady ? undefined : 'No model provider is configured on the backend'}
          onClick={() => void handleAIEdit()}
        >
          {aiEditing ? 'Editing…' : 'AI edit'}
        </button>
        <button
          className="btn ghost"
          disabled={!aiReady}
          title={aiReady ? undefined : 'No model provider is configured on the backend'}
          onClick={() => void handleGetSuggestions()}
        >
          Suggestions
        </button>
      </div>

      <div className="ai-experimental">
        <span className="tag">Experimental / Learning</span>
        <span>
          <strong>AI edit</strong> and <strong>Suggestions</strong> are advisory only. Verified additions
          have measured lift; experimental suggestions are unvalidated and do not change the deterministic
          score. Both stay disabled until a model provider is configured.
        </span>
      </div>

      {status && (
        <div className={`status ${status.kind}`} role={status.kind === 'error' ? 'alert' : 'status'} style={{ marginTop: '1.1rem' }}>
          <span>{status.text}</span>
          <button className="status-close" onClick={() => setStatus(null)} aria-label="Dismiss">
            ×
          </button>
        </div>
      )}

      <div className="row" style={{ marginTop: '0.9rem' }}>
        <button className="btn quiet sm" onClick={() => void handleDownloadPDF()} disabled={!hasResume}>
          Export PDF
        </button>
        <button className="btn quiet sm" onClick={() => void handleDownloadDOCX()} disabled={!hasResume}>
          Export DOCX
        </button>
        <button className="btn quiet sm" onClick={resetSample}>
          Reset to sample resume
        </button>
      </div>

      <p className="hero-note" style={{ marginTop: '1rem', maxWidth: '48rem' }}>
        <strong>Auto-edit</strong> aligns your wording to the posting and repairs ATS structure without adding
        experience it cannot find. <strong>AI edit</strong> is opt-in, marks every proposed insertion in
        brackets before you accept it, and separates measured-evidence additions from experimental
        cold-start suggestions. Neither changes the score until you apply the edit and re-evaluate;
        unsupported skills stay gaps.
        {!aiReady && (
          <> <strong>AI edit</strong> and <strong>Suggestions</strong> are switched off in this build — no model provider is configured on the backend.</>
        )}
        {!trainingCorpus.enabled && (
          <> The keyword-evidence corpus is switched off in this build, so no new evidence is being collected. <strong>AI edit</strong> can still offer experimental suggestions for terms with adjacent evidence in your resume; they do not change the score. Terms without adjacent evidence stay gaps.</>
        )}
      </p>

      {running ? (
        <div className="progress">
          <ol>
            {STAGES.map((label, i) => (
              <li key={label} className={i <= stage ? 'on' : ''}>
                {label}
              </li>
            ))}
          </ol>
        </div>
      ) : null}

      {autoResult && (
        <div className="panel auto">
          <div className="panel-head">
            <h3>Auto-edit result</h3>
            <span className="meta">
              {autoResult.verdict === 'edited'
                ? 'Edits applied'
                : autoResult.verdict === 'no-edits-needed'
                  ? 'Already matching'
                  : 'Manual edit required'}
            </span>
          </div>

          <p>{autoResult.reason}</p>

          <div className="grid-2 mb-1">
            <div className="card">
              <p className="meta">Fit</p>
              <p style={{ margin: 0 }}>
                <strong>{autoResult.beforeOverall}</strong> → <strong>{autoResult.afterOverall}</strong>{' '}
                {autoResult.improvement > 0 ? (
                  <span className="check-pass">(+{autoResult.improvement})</span>
                ) : (
                  <span className="meta">(unchanged)</span>
                )}
              </p>
              <p className="meta" style={{ marginTop: '0.4rem' }}>
                Exact-term coverage {autoResult.coverageBefore} → {autoResult.coverageAfter} of{' '}
                {autoResult.coverageTotal}
              </p>
            </div>
            <div className="card">
              <p className="meta">Still needs you</p>
              {autoResult.unresolvedTerms.length ? (
                <div className="keywords">
                  {autoResult.unresolvedTerms.map((term) => (
                    <span key={term} className="chip missing">
                      {term}
                    </span>
                  ))}
                </div>
              ) : (
                <p style={{ margin: 0 }} className="check-pass">
                  Nothing outstanding.
                </p>
              )}
            </div>
          </div>

          {autoResult.changes.length > 0 && (
            <div className="mb-1">
              <p className="meta mb-1">Change log</p>
              <ul className="note-list">
                {autoResult.changes.map((change, i) => (
                  <li key={`${change.type}-${i}`}>
                    <strong style={{ color: CHANGE_TONE[change.type] ?? '#333' }}>
                      {CHANGE_LABEL[change.type] ?? change.type}
                    </strong>{' '}
                    · {change.description}
                  </li>
                ))}
              </ul>
            </div>
          )}

          {autoResult.gaps.length > 0 && (
            <div className="mb-1">
              <p className="meta mb-1">Required-skill gaps</p>
              <table className="table">
                <thead>
                  <tr>
                    <th>Skill</th>
                    <th>Posting asks for</th>
                    <th>What to do</th>
                  </tr>
                </thead>
                <tbody>
                  {autoResult.gaps.map((gap) => (
                    <tr key={gap.term}>
                      <td>
                        <span className={`chip ${gap.status}`}>{gap.term}</span>
                      </td>
                      <td>{gap.requirement || <span className="meta">no matching line</span>}</td>
                      <td>{gap.suggestion}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}

          <div className="panel-actions mb-1">
            <button
              className="btn"
              disabled={autoResult.changes.length === 0}
              onClick={() => {
                setResumeText(autoResult.cleanResume)
                setEditedResume('')
                setAiDraft('')
                setAiFallback(null)
                setAiRecommendations([])
                setAutoResult(null)
                setResumeFile(null)
              }}
            >
              Apply edited resume
            </button>
            <button className="btn ghost" onClick={() => setAutoResult(null)}>
              Discard
            </button>
          </div>

          <p className="meta mb-1">Preview — bracketed text marks each change</p>
          <textarea className="preview" value={autoResult.editedResume} readOnly spellCheck={false} />

          <ul className="note-list" style={{ marginTop: '0.9rem', fontSize: '0.85rem' }}>
            {autoResult.notes.map((note) => (
              <li key={note}>{note}</li>
            ))}
          </ul>
        </div>
      )}

      {editedResume && (
        <div className="panel ai">
          <div className="panel-head">
            <h3>
              {aiFallback
                ? 'Automatic edit (AI draft discarded)'
                : aiOnlySuggested
                  ? 'Experimental AI suggestions'
                  : 'AI-edited resume'}
            </h3>
            <span className="meta">
              {aiFallback
                ? 'Nothing inserted — gaps reported'
                : aiOnlySuggested
                  ? 'Unvalidated — review every bracketed line'
                  : 'Verified additions in [brackets]'}
            </span>
          </div>
          {aiFallback ? (
            <p>{aiFallback}</p>
          ) : aiOnlySuggested ? (
            <p>
              No corpus evidence yet. These suggestions are advisory and do not change the match score.
              Accept only what is true; unsupported terms stay gaps.
            </p>
          ) : (
            <p>
              Verified additions have measured lift. The deterministic score is unchanged until you apply
              the edit and re-evaluate. Read every bracketed line before you use it.
            </p>
          )}

          {visibleAiRecommendations.length > 0 && (
            <ul className="ai-tiers">
              {visibleAiRecommendations.map((recommendation) => (
                <li
                  key={recommendation.keyword}
                  className={`ai-tier ${recommendation.tier.toLowerCase()}`}
                >
                  <span className="tag">{recommendation.label}</span>
                  <div>
                    <strong>{recommendation.keyword}</strong>
                    <p className="meta">
                      {recommendation.stats.sampleSize} sample
                      {recommendation.stats.sampleSize === 1 ? '' : 's'}
                      {recommendation.stats.observedLift === null
                        ? ' · no measured lift'
                        : ` · lift +${recommendation.stats.observedLift}`}
                      {recommendation.tier === 'VERIFIED'
                        ? ` · historical boost +${recommendation.scoreImpact}`
                        : ' · score impact 0'}
                    </p>
                    <p>{recommendation.reason}</p>
                    {recommendation.bracketedAddition && (
                      <code className="ai-bracket">{recommendation.bracketedAddition}</code>
                    )}
                  </div>
                </li>
              ))}
            </ul>
          )}

          {!aiFallback && trainingCorpus.enabled && visibleAiRecommendations.length > 0 && (
            <label className="consent-row">
              <input
                type="checkbox"
                checked={feedbackConsent}
                onChange={(e) => setFeedbackConsent(e.target.checked)}
              />
              <span>
                <strong>Record my decisions about these suggestions.</strong> Optional. If you
                tick this, accepting, rejecting, or changing a verified or experimental suggestion
                stores the keyword, tier, sample size, observed lift, and posting context for up to{' '}
                {trainingCorpus.retentionDays} days. It is kept separately from score-lift evidence
                and never changes the match score or the evidence gate. It is deleted with your
                account.
                <span className="meta"> Consent {trainingCorpus.consentVersion}.</span>
              </span>
            </label>
          )}

          <div className="panel-actions mb-1">
            <button className="btn" onClick={useEditedResume}>
              Use edited version
            </button>
            <button
              className="btn ghost"
              onClick={() => {
                void sendSuggestionFeedback('REJECTED')
                setEditedResume('')
                setAiDraft('')
                setAiFallback(null)
                setAiRecommendations([])
                setFeedbackConsent(false)
              }}
            >
              Discard
            </button>
          </div>
          <textarea className="preview" value={editedResume} readOnly spellCheck={false} />
        </div>
      )}

      {showSuggestions && (
        <div className="panel suggest">
          <div className="panel-head">
            <h3>Suggestions</h3>
            <button className="btn ghost sm" onClick={() => setShowSuggestions(false)}>
              Close
            </button>
          </div>
          <div style={{ whiteSpace: 'pre-wrap', lineHeight: '1.62' }}>{suggestions}</div>
        </div>
      )}
    </div>
  )
}
