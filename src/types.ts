export type AxisKey = 'skills' | 'experience' | 'stack' | 'seniority' | 'domain'

export type KeywordStatus = 'matched' | 'partial' | 'missing'

export type Verdict = 'strong' | 'good' | 'fair' | 'weak'

export interface JobPosting {
  id: string
  company: string
  title: string
  location: string
  type: string
  seniority: string
  domain: string
  posted: string
  salary: string
  description: string
}

export interface AxisScore {
  key: AxisKey
  label: string
  score: number
  weight: number
  rationale: string
}

export interface KeywordHit {
  term: string
  family: string
  status: KeywordStatus
  evidence?: string
}

export interface EvidenceRow {
  requirement: string
  quote: string | null
  strength: 'strong' | 'weak' | 'none'
}

export interface AtsCheck {
  label: string
  pass: boolean
  detail: string
}

export interface ActionItem {
  title: string
  body: string
  impact: 'high' | 'med'
}

/**
 * An optional second opinion from the cross-encoder sidecar. It is advisory:
 * `overall` and `verdict` above are still the deterministic product score.
 */
export interface RerankerSignal {
  score: number
  verdict: Verdict
  model: string
  note: string
}

export interface EvaluationReport {
  id: string
  createdAt: string
  job: JobPosting
  resumeName: string
  overall: number
  confidence: number
  verdict: Verdict
  axes: AxisScore[]
  keywords: KeywordHit[]
  evidence: EvidenceRow[]
  ats: AtsCheck[]
  actions: ActionItem[]
  notes: string[]
  /** True only when this report's sample was consented to and stored. */
  consentToTraining?: boolean | null
  reranker?: RerankerSignal
}

export interface EvaluationInput {
  resumeText: string
  resumeName: string
  job: JobPosting
}

export type ResumeChangeType = 'add-term' | 'canonicalize' | 'reorder' | 'ats-fix'

export interface ResumeChange {
  type: ResumeChangeType
  description: string
  before: string
  after: string
}

export type ResumeEditVerdict = 'edited' | 'no-edits-needed' | 'manual-only'

export interface GapItem {
  term: string
  status: 'missing' | 'partial'
  requirement: string
  suggestion: string
}

export interface ResumeEditResult {
  resumeName: string
  needsEditing: boolean
  verdict: ResumeEditVerdict
  reason: string
  editedResume: string
  cleanResume: string
  changes: ResumeChange[]
  beforeOverall: number
  afterOverall: number
  improvement: number
  coverageBefore: number
  coverageAfter: number
  coverageTotal: number
  unresolvedTerms: string[]
  gaps: GapItem[]
  notes: string[]
}
