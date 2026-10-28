import type {
  ActionItem,
  AtsCheck,
  AxisScore,
  EvaluationInput,
  EvaluationReport,
  EvidenceRow,
  JobPosting,
  KeywordHit,
  KeywordStatus,
  Verdict,
} from '../types'

interface SkillDef {
  term: string
  aliases: string[]
  family: 'skills' | 'stack' | 'domain' | 'method'
}

const SKILLS: SkillDef[] = [
  { term: 'python', aliases: ['python3'], family: 'stack' },
  { term: 'pytorch', aliases: ['torch'], family: 'stack' },
  { term: 'tensorflow', aliases: ['tf ', 'keras'], family: 'stack' },
  { term: 'scikit-learn', aliases: ['sklearn', 'scikit learn'], family: 'stack' },
  { term: 'lightgbm', aliases: ['lgbm', 'gbdt'], family: 'stack' },
  { term: 'xgboost', aliases: ['xgb'], family: 'stack' },
  { term: 'spark', aliases: ['pyspark', 'apache spark'], family: 'stack' },
  { term: 'sql', aliases: ['postgres', 'bigquery'], family: 'stack' },
  { term: 'aws', aliases: ['sagemaker', 's3', 'ecs', 'amazon web services'], family: 'stack' },
  { term: 'gcp', aliases: ['google cloud', 'vertex', 'bigquery'], family: 'stack' },
  { term: 'docker', aliases: ['containers', 'containerized'], family: 'stack' },
  { term: 'kubernetes', aliases: ['k8s'], family: 'stack' },
  { term: 'fastapi', aliases: ['flask', 'inference service'], family: 'stack' },
  { term: 'mlflow', aliases: ['experiment tracking', 'w&b', 'wandb'], family: 'stack' },
  { term: 'terraform', aliases: ['iac', 'infrastructure as code'], family: 'stack' },
  { term: 'ranking', aliases: ['learning-to-rank', 'ltr', 'ndcg', 'rerank'], family: 'skills' },
  { term: 'retrieval', aliases: ['two-tower', 'two tower', 'recsys', 'recommender'], family: 'skills' },
  { term: 'nlp', aliases: ['named-entity', 'ner', 'transformers', 'spacy'], family: 'skills' },
  { term: 'llm', aliases: ['llms', 'llama', 'mistral', 'language model'], family: 'skills' },
  { term: 'rag', aliases: ['retrieval-augmented', 'retrieval augmented'], family: 'skills' },
  { term: 'a/b testing', aliases: ['ab test', 'online experiment', 'cuped'], family: 'method' },
  { term: 'feature stores', aliases: ['feature store', 'feature pipeline'], family: 'skills' },
  { term: 'mlops', aliases: ['model registry', 'model monitoring'], family: 'skills' },
  { term: 'computer vision', aliases: ['cv ', 'object detection', 'warehouse sku'], family: 'skills' },
  { term: 'calibration', aliases: ['calibrated', 'opaque match'], family: 'method' },
  { term: 'embeddings', aliases: ['encoder', 'vector'], family: 'skills' },
  { term: 'hipaa', aliases: ['phi', 'clinical', 'ehr'], family: 'domain' },
  { term: 'credit risk', aliases: ['pd/lgd', 'scorecard', 'sr 11-7'], family: 'domain' },
  { term: 'search', aliases: ['query understanding', 'marketplace'], family: 'domain' },
  { term: 'typescript', aliases: ['react', 'node'], family: 'stack' },
  { term: 'go', aliases: ['golang'], family: 'stack' },
]

const SENIORITY_RANK: Record<string, number> = {
  intern: 0,
  junior: 1,
  'mid-senior': 2,
  mid: 2,
  senior: 3,
  lead: 4,
  staff: 4,
  principal: 5,
  director: 5,
}

function normalize(text: string) {
  // Collapse all whitespace, not just the ends. Terms that open a line — the
  // resume's own title, a bullet's first word — are otherwise invisible to the
  // space-delimited checks below.
  return ` ${text.toLowerCase().replace(/[\u2013\u2014]/g, '-').replace(/\s+/g, ' ')} `
}

function yearsMentioned(text: string) {
  const matches = [...text.matchAll(/(\d+)\s*\+?\s*(?:years|yrs)/gi)]
  const values = matches.map((m) => Number(m[1])).filter((n) => n > 0 && n < 50)
  return values.length ? Math.max(...values) : null
}

function resumeSeniority(text: string) {
  const n = normalize(text)
  if (n.includes(' principal ')) return 5
  if (n.includes(' staff ')) return 4
  if (n.includes(' lead ')) return 4
  if (n.includes(' senior ')) return 3
  if (n.includes(' junior ') || n.includes(' intern ')) return 1
  return 2
}

function jobSeniority(label: string | undefined) {
  // Longest key wins, so a label matches the most specific rank it contains.
  // "Mid-Senior" contains both "mid-senior" and "senior"; picking by iteration
  // order made the answer depend on the table's order, which is exactly the kind
  // of accidental behaviour that lets two implementations drift apart.
  const key = (label ?? '').toLowerCase()
  let best: string | null = null
  for (const name of Object.keys(SENIORITY_RANK)) {
    if (key.includes(name) && (best === null || name.length > best.length)) {
      best = name
    }
  }
  return best === null ? 3 : SENIORITY_RANK[best]
}

function isWordChar(ch: string) {
  return (ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9')
}

/**
 * Whether a whole term occurs, rather than a term-shaped run inside a longer
 * word. "go" is a skill; "algorithm" is not a mention of it. The scorer used to
 * use a plain substring test, so "storage" counted as RAG, "research" as search
 * and "philosophy" as HIPAA. Boundaries are alphanumeric, which keeps "s3",
 * "scikit-learn" and "a/b testing" working while stopping those collisions.
 */
function containsTerm(haystack: string, needle: string) {
  const term = needle.trim().toLowerCase()
  if (!term) return false
  const text = haystack.toLowerCase()
  let from = 0
  while (from <= text.length - term.length) {
    const at = text.indexOf(term, from)
    if (at === -1) return false
    const before = at > 0 ? text[at - 1]! : ''
    const after = at + term.length < text.length ? text[at + term.length]! : ''
    if (!isWordChar(before) && !isWordChar(after)) return true
    from = at + 1
  }
  return false
}

function sentenceWindow(text: string, needle: string) {
  const parts = text.split(/(?<=[.!?\n])\s+/)
  const hit = parts.find((p) => containsTerm(p, needle))
  return hit ? hit.replace(/\s+/g, ' ').trim() : undefined
}

function findSkill(haystack: string, skill: SkillDef): { status: KeywordStatus; evidence?: string } {
  const needles = [skill.term, ...skill.aliases]
  for (const needle of needles) {
    if (containsTerm(haystack, needle)) {
      return { status: 'matched', evidence: sentenceWindow(haystack, needle.trim()) }
    }
  }
  const familyHits: Record<string, string[]> = {
    pytorch: ['tensorflow', 'keras'],
    tensorflow: ['pytorch'],
    aws: ['gcp', 'azure'],
    gcp: ['aws'],
    lightgbm: ['xgboost'],
    xgboost: ['lightgbm'],
  }
  const cousins = familyHits[skill.term] ?? []
  if (cousins.some((c) => haystack.includes(c))) return { status: 'partial' }
  return { status: 'missing' }
}

function clamp(n: number, min = 32, max = 96) {
  return Math.round(Math.min(max, Math.max(min, n)))
}

function verdictFor(score: number): Verdict {
  if (score >= 82) return 'strong'
  if (score >= 70) return 'good'
  if (score >= 58) return 'fair'
  return 'weak'
}

function coverageScore(hits: KeywordHit[], families: SkillDef['family'][]) {
  const subset = hits.filter((h) => {
    const def = SKILLS.find((s) => s.term === h.term)
    return def && families.includes(def.family)
  })
  if (!subset.length) return 62
  const points = subset.reduce((sum, h) => {
    if (h.status === 'matched') return sum + 1
    if (h.status === 'partial') return sum + 0.45
    return sum
  }, 0)
  return clamp(38 + (points / subset.length) * 62)
}

export function evaluateResume(input: EvaluationInput): EvaluationReport {
  const resume = normalize(input.resumeText)
    const jd = normalize(input.job.description + ' ' + (input.job.title ?? '') + ' ' + (input.job.domain ?? ''))
  const required = SKILLS.filter((skill) => findSkill(jd, skill).status === 'matched')

  const keywords: KeywordHit[] = required.map((skill) => {
    const hit = findSkill(resume, skill)
    return {
      term: skill.term,
      family: skill.family,
      status: hit.status,
      evidence: hit.evidence,
    }
  })

  const resumeYears = yearsMentioned(input.resumeText) ?? 0
  const jobYears = yearsMentioned(input.job.description) ?? 5
  const yearRatio = resumeYears >= jobYears ? 1 : resumeYears / Math.max(jobYears, 1)
  const experience = clamp(40 + yearRatio * 50 + (containsTerm(resume, 'production') ? 6 : 0))

  const seniorityGap = resumeSeniority(input.resumeText) - jobSeniority(input.job.seniority)
  const seniority = clamp(70 + seniorityGap * 8)

  const domainText = input.job.domain ?? ''
  const domainNeedles = domainText.toLowerCase().split(/[/,]| and /)
  const domainHits = domainNeedles.filter((d) => d.trim() && containsTerm(resume, d.trim().split(' ')[0]!))
  const extraDomain =
    (domainText.toLowerCase().includes('health') && (containsTerm(resume, 'clinical') || containsTerm(resume, 'health'))) ||
    (domainText.toLowerCase().includes('search') && containsTerm(resume, 'search')) ||
    (domainText.toLowerCase().includes('risk') && containsTerm(resume, 'risk')) ||
    (domainText.toLowerCase().includes('logistics') && containsTerm(resume, 'warehouse'))
  const domain = clamp(48 + domainHits.length * 12 + (extraDomain ? 18 : 0))

  const skills = coverageScore(keywords, ['skills', 'method'])
  const stack = coverageScore(keywords, ['stack'])

  const axes: AxisScore[] = [
    {
      key: 'skills',
      label: 'Skills overlap',
      score: skills,
      weight: 0.35,
      rationale:
        skills >= 80
          ? 'Core problem skills in the posting are evidenced on the resume, not just listed.'
          : 'Several role-defining skills are thin or absent. Do not invent them—pull real work forward or skip the role.',
    },
    {
      key: 'experience',
      label: 'Experience depth',
      score: experience,
      weight: 0.25,
      rationale: resumeYears
        ? `Resume signals ~${resumeYears} years vs a posting that asks for ~${jobYears}+. Tenure is a proxy, not a substitute for shipped systems.`
        : 'Tenure is hard to parse. Add explicit dates and years on the resume if they are true.',
    },
    {
      key: 'stack',
      label: 'Tooling / stack',
      score: stack,
      weight: 0.2,
      rationale:
        stack >= 75
          ? 'Enough of the requested stack is present to pass a first technical screen.'
          : 'Stack mismatch is the cheapest honest fix: name the tools you actually used, with context.',
    },
    {
      key: 'seniority',
      label: 'Seniority fit',
      score: seniority,
      weight: 0.1,
      rationale:
        seniorityGap >= 0
          ? 'Title trajectory meets or exceeds the posting. Staff/lead claims still need scope evidence.'
          : 'The posting sits above the latest title on the resume. Scope of ownership matters more than the word Staff.',
    },
    {
      key: 'domain',
      label: 'Domain / industry',
      score: domain,
      weight: 0.1,
      rationale:
        domain >= 70
          ? 'Industry language on the resume will help a recruiter map you quickly.'
          : 'Domain transfer is possible, but the posting will filter for in-industry vocabulary unless you translate your work.',
    },
  ]

  const overall = clamp(axes.reduce((sum, axis) => sum + axis.score * axis.weight, 0))
  const wordCount = input.resumeText.trim().split(/\s+/).length
  const confidence = clamp(55 + Math.min(wordCount / 12, 25) + (keywords.length > 6 ? 8 : 0), 40, 92)

  const requirements = input.job.description
    .split('\n')
    .map((line) => line.replace(/^[•\-\*]\s*/, '').trim())
    .filter((line) => line.length > 28 && /[a-z]/i.test(line))
    .slice(0, 6)

  const evidence: EvidenceRow[] = requirements.map((requirement) => {
    const tokens = requirement
      .toLowerCase()
      .split(/[^a-z0-9+/#]+/)
      .filter((t) => t.length > 4)
    const quote = input.resumeText
      .split('\n')
      .map((l) => l.trim())
      .find((line) => tokens.filter((t) => line.toLowerCase().includes(t)).length >= 2)
    if (quote) {
      return { requirement, quote, strength: tokens.length >= 3 ? 'strong' : 'weak' }
    }
    return { requirement, quote: null, strength: 'none' }
  })

  // The leading boundary keeps this linear. Without it the engine retries at
  // every character of a long run that has no '@', which is quadratic: a
  // 100 KB resume took over a minute to reject. Matches the Java scorer.
  const hasEmail = /(?<![A-Z0-9._%+-])[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}/i.test(input.resumeText)
  const hasSections = /experience|skills|education/i.test(input.resumeText)
  const hasDates = /(20\d{2}|19\d{2})/.test(input.resumeText)
  const hasBullets = /(^|\n)\s*[•\-\*]/.test(input.resumeText)
  const tooFancy = /\|{3,}|lorem ipsum/i.test(input.resumeText)

  const ats: AtsCheck[] = [
    {
      label: 'Parseable contact',
      pass: hasEmail,
      detail: hasEmail ? 'Email is plain text—ATS can route you.' : 'Add a plain-text email. Icons and text boxes drop out of parsers.',
    },
    {
      label: 'Canonical sections',
      pass: hasSections,
      detail: hasSections
        ? 'Experience / skills / education headings are present.'
        : 'Use standard headings. Creative labels (“Where I’ve been”) get dropped.',
    },
    {
      label: 'Dated history',
      pass: hasDates,
      detail: hasDates ? 'Year tokens are present for tenure inference.' : 'Add start/end years. Models (and recruiters) need them.',
    },
    {
      label: 'Line-level achievements',
      pass: hasBullets,
      detail: hasBullets ? 'Bullet structure is ATS-safe.' : 'Break paragraphs into bullets with verbs and numbers.',
    },
    {
      label: 'Layout risk',
      pass: !tooFancy,
      detail: tooFancy
        ? 'Multi-column or placeholder artifacts will scramble parse order.'
        : 'No obvious multi-column wreckage in the pasted text.',
    },
  ]

  const missing = keywords.filter((k) => k.status === 'missing').slice(0, 4)
  const actions: ActionItem[] = [
    missing.length
      ? {
          title: `Surface ${missing.map((m) => m.term).join(', ')} only if true`,
          body: 'If you used these tools, name them next to the system they served. If you did not, leave them off. Keyword stuffing is detectable and unethical.',
          impact: 'high',
        }
      : {
          title: 'Lead with the ranking/search artifacts',
          body: 'The posting cares about metrics and serving constraints. Move NDCG, latency, and evaluation design above generic “built models.”',
          impact: 'high',
        },
    {
      title: 'Quantify the on-call / production contract',
      body: 'Staff postings filter for people who have owned failure. One bullet on incidents, SLOs, or rollback beats three bullets on architectures.',
      impact: 'high',
    },
    {
      title: 'Translate domain language',
      body: extraDomain
        ? 'You already have domain vocabulary. Keep it; do not dilute it with generic AI adjectives.'
        : `Map your work onto ${domainText} terms without fabricating industry years.`,
      impact: 'med',
    },
  ]

  const notes = [
    'This frontend run is a lexical + ontology overlap model with simple seniority/tenure heuristics. It is a stand-in for the later retrieval + cross-encoder stack.',
    'A high score means the document is recoverable against this posting. It is not a hiring recommendation and it cannot see unpublished work.',
    'Never add skills you cannot defend in a screen. The backend should refuse to “optimize” toward fabrication.',
  ]

  return {
    id: `${input.job.id}-${Date.now()}`,
    createdAt: new Date().toISOString(),
    job: input.job,
    resumeName: input.resumeName,
    overall,
    confidence,
    verdict: verdictFor(overall),
    axes,
    keywords,
    evidence,
    ats,
    actions,
    notes,
  }
}

const STORAGE_KEY = 'pelagic.report'
const RESUME_KEY = 'pelagic.resume'

export function saveReport(report: EvaluationReport) {
  sessionStorage.setItem(STORAGE_KEY, JSON.stringify(report))
}

export function loadReport(): EvaluationReport | null {
  const raw = sessionStorage.getItem(STORAGE_KEY)
  if (!raw) return null
  try {
    return JSON.parse(raw) as EvaluationReport
  } catch {
    return null
  }
}

export function saveResumeDraft(text: string, name: string) {
  sessionStorage.setItem(RESUME_KEY, JSON.stringify({ text, name }))
}

export function loadResumeDraft(): { text: string; name: string } | null {
  const raw = sessionStorage.getItem(RESUME_KEY)
  if (!raw) return null
  try {
    return JSON.parse(raw) as { text: string; name: string }
  } catch {
    return null
  }
}

const PENDING_JOB_KEY = 'pelagic.pending-job'

/**
 * A posting handed to the workspace from somewhere else — the tracker's "score
 * this posting". Carried in sessionStorage rather than router state, because
 * state is lost on a reload and this is meant to survive one.
 *
 * Reading and clearing are separate on purpose: React can call a state
 * initializer more than once in development, and only the clearing has to
 * happen exactly once.
 */
export function savePendingJob(job: JobPosting) {
  sessionStorage.setItem(PENDING_JOB_KEY, JSON.stringify(job))
}

export function loadPendingJob(): JobPosting | null {
  const raw = sessionStorage.getItem(PENDING_JOB_KEY)
  if (!raw) return null
  try {
    return JSON.parse(raw) as JobPosting
  } catch {
    return null
  }
}

export function clearPendingJob() {
  sessionStorage.removeItem(PENDING_JOB_KEY)
}
