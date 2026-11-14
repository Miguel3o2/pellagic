import type { EvaluationReport, EvidenceRow } from '../types'

/**
 * API base URL.
 *
 * - Development: empty string, so requests go to the Vite dev server, which
 *   proxies /api, /oauth2 and /login/oauth2 to the backend (see vite.config.ts).
 * - Production: set VITE_API_URL to the deployed backend origin (e.g.
 *   https://api.example.com). Leave it empty when the API is served from the
 *   same origin as the site.
 */
export const API_BASE_URL = (import.meta.env.VITE_API_URL ?? '').replace(/\/$/, '')

/** fetch() rejects with an opaque TypeError when the server is unreachable. */
async function safeFetch(url: string, init?: RequestInit): Promise<Response> {
  try {
    return await fetch(url, init)
  } catch {
    throw new Error(
      'Cannot reach the server. Check your connection, or make sure the backend is running and VITE_API_URL points at it.'
    )
  }
}

export interface AuthResult {
  token?: string
  email?: string
  name?: string
  emailVerified?: boolean
  requiresVerification?: boolean
  codeDelivery?: 'email' | 'console'
  message?: string
}

export async function login(input: { email: string; password: string }): Promise<AuthResult> {
  const response = await safeFetch(`${API_BASE_URL}/api/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(input),
  })
  const data = await response.json().catch(() => ({}))
  if (!response.ok) throw new Error(data.message || data.error || 'Sign-in failed')
  return data
}

export async function registerUser(input: {
  name: string
  email: string
  password: string
  /** The version of the Terms/Privacy page the form displayed. */
  termsVersion: string
  acceptedTerms: boolean
}): Promise<AuthResult> {
  const response = await safeFetch(`${API_BASE_URL}/api/auth/register`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(input),
  })
  const data = await response.json().catch(() => ({}))
  if (!response.ok) throw new Error(data.message || data.error || 'Could not create account')
  return data
}

export async function verifyCode(input: { email: string; code: string }): Promise<AuthResult> {
  const response = await safeFetch(`${API_BASE_URL}/api/auth/verify`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(input),
  })
  const data = await response.json().catch(() => ({}))
  if (!response.ok) throw new Error(data.message || data.error || 'Verification failed')
  return data
}

export async function resendVerification(email: string) {
  const response = await safeFetch(
    `${API_BASE_URL}/api/auth/send-verification?email=${encodeURIComponent(email)}`,
    { method: 'POST' }
  )
  const data = await response.json().catch(() => ({}))
  if (!response.ok) throw new Error(data.message || data.error || 'Failed to resend code')
  return data
}

/**
 * Asks for a reset code. The answer is the same whether or not the address has
 * an account here — deliberately, so this cannot be used to find out.
 */
export async function forgotPassword(email: string) {
  const response = await safeFetch(`${API_BASE_URL}/api/auth/forgot-password`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email }),
  })
  const data = await response.json().catch(() => ({}))
  if (!response.ok) throw new Error(data.message || data.error || 'Could not start the reset')
  return data as { message?: string; codeDelivery?: 'email' | 'console' }
}

/**
 * Spends a reset code and sets a new password. The backend signs the person in
 * on the way out, and signing in is what retires every session opened before the
 * reset.
 */
export async function resetPassword(input: {
  email: string
  code: string
  newPassword: string
}): Promise<AuthResult> {
  const response = await safeFetch(`${API_BASE_URL}/api/auth/reset-password`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(input),
  })
  const data = await response.json().catch(() => ({}))
  if (!response.ok) throw new Error(data.message || data.error || 'Could not reset your password')
  return data
}

export interface TrainingCorpusConfig {
  /** True only when the backend has a valid encryption key and storage is on. */
  enabled: boolean
  retentionDays: number
  consentVersion: string
  minSamples: number
  minGroup: number
  minLift: number
}

export interface AppConfig {
  providers: string[]
  codeDelivery: 'email' | 'console'
  /** True when the backend has a model provider behind the opt-in AI editor. */
  aiEditor: boolean
  /**
   * Domains sign-up is restricted to, e.g. ['gmail.com', 'googlemail.com'].
   * Empty means the backend accepts any domain.
   */
  signupDomains: string[]
  /** Opt-in, encrypted resume corpus and the evidence thresholds behind AI edits. */
  trainingCorpus: TrainingCorpusConfig
  /** Billing is only offered when the backend has every Stripe value it needs. */
  billing: {
    provider: string
    enabled: boolean
  }
  /** The Terms/Privacy version the sign-up form must send back. */
  terms: {
    version: string
  }
}

/** The shape to fall back on when the backend cannot be reached. */
const FALLBACK_CONFIG: AppConfig = {
  providers: [],
  codeDelivery: 'console',
  aiEditor: false,
  signupDomains: [],
  trainingCorpus: {
    enabled: false,
    retentionDays: 365,
    consentVersion: '2026-10-30',
    minSamples: 20,
    minGroup: 5,
    minLift: 3,
  },
  billing: {
    provider: 'stripe',
    enabled: false,
  },
  terms: {
    version: '2026-11-05',
  },
}

/** Runtime capabilities of the backend. Falls back to safe defaults when offline. */
export async function getConfig(): Promise<AppConfig> {
  try {
    const response = await safeFetch(`${API_BASE_URL}/api/config`)
    if (!response.ok) {
      return { ...FALLBACK_CONFIG }
    }
    const data = await response.json()
    const corpus = data.trainingCorpus ?? {}
    const billing = data.billing ?? {}
    const terms = data.terms ?? {}
    return {
      providers: Array.isArray(data.providers) ? data.providers : [],
      codeDelivery: data.codeDelivery === 'email' ? 'email' : 'console',
      aiEditor: data.aiEditor === true,
      signupDomains: Array.isArray(data.signupDomains) ? data.signupDomains : [],
      trainingCorpus: {
        enabled: corpus.enabled === true,
        retentionDays: Number.isFinite(corpus.retentionDays) ? corpus.retentionDays : 365,
        consentVersion:
          typeof corpus.consentVersion === 'string' ? corpus.consentVersion : '2026-10-30',
        minSamples: Number.isFinite(corpus.minSamples) ? corpus.minSamples : 20,
        minGroup: Number.isFinite(corpus.minGroup) ? corpus.minGroup : 5,
        minLift: Number.isFinite(corpus.minLift) ? corpus.minLift : 3,
      },
      billing: {
        provider: typeof billing.provider === 'string' ? billing.provider : 'stripe',
        enabled: billing.enabled === true,
      },
      terms: {
        version: typeof terms.version === 'string' ? terms.version : '2026-11-05',
      },
    }
  } catch {
    return { ...FALLBACK_CONFIG }
  }
}

function getAuthHeaders() {
  const token = localStorage.getItem('token')
  const headers: Record<string, string> = {}
  if (token) {
    headers['Authorization'] = `Bearer ${token}`
  }
  return headers
}

function handleUnauthorized() {
  localStorage.removeItem('token')
  localStorage.removeItem('user')
  if (!window.location.pathname.startsWith('/login')) {
    window.location.assign('/login')
  }
}

async function ensureOk(response: Response, fallback: string): Promise<Response> {
  if (response.ok) return response
  if (response.status === 401) {
    handleUnauthorized()
    throw new Error('Your session expired. Please sign in again.')
  }
  const error = await response.json().catch(() => ({}))
  throw new Error(error.error || error.message || fallback)
}

export async function extractTextFromFile(file: File) {
  const formData = new FormData()
  formData.append('resumeFile', file)

  const response = await ensureOk(
    await safeFetch(`${API_BASE_URL}/api/extract-text`, {
      method: 'POST',
      headers: getAuthHeaders(),
      body: formData,
    }),
    'Text extraction failed'
  )

  const data = await response.json()
  return data.text
}

export async function evaluateResume(input: {
  resumeText: string
  resumeName: string
  job: any
  /** Explicit opt-in; false or omitted means the resume is not stored. */
  consentToTraining?: boolean
}) {
  const response = await ensureOk(
    await safeFetch(`${API_BASE_URL}/api/evaluate`, {
      method: 'POST',
      headers: {
        ...getAuthHeaders(),
        'Content-Type': 'application/json',
      },
      body: JSON.stringify(input),
    }),
    'Evaluation failed'
  )

  return response.json()
}

export async function evaluateResumeWithFile(input: {
  resumeFile: File
  resumeName: string
  job: any
  /** Explicit opt-in; false or omitted means the resume is not stored. */
  consentToTraining?: boolean
}) {
  const formData = new FormData()
  formData.append('resumeFile', input.resumeFile)
  formData.append('resumeName', input.resumeName)
  formData.append('job', JSON.stringify(input.job))
  formData.append('consentToTraining', String(input.consentToTraining === true))

  const response = await ensureOk(
    await safeFetch(`${API_BASE_URL}/api/evaluate/file`, {
      method: 'POST',
      headers: getAuthHeaders(),
      body: formData,
    }),
    'Evaluation failed'
  )

  return response.json()
}

export type EditorTier = 'MATCHED' | 'VERIFIED' | 'SUGGESTED' | 'OMITTED'

export interface EditorRecommendationStats {
  sampleSize: number
  observedLift: number | null
  matchedSamples: number
  missingSamples: number
  minSamples: number
  minGroup: number
  minLift: number
}

/** One term's outcome from the AI editor's evidence gate. */
export interface EditorRecommendation {
  keyword: string
  tier: EditorTier
  label: string
  reason: string
  stats: EditorRecommendationStats
  /** Historical lift for a verified term; zero for suggestions and omissions. */
  scoreImpact: number
  bracketedAddition?: string
  implicitSupport: boolean
}

/**
 * What the optional AI editor returns. `fallback` means the model's draft was
 * thrown away for writing claims the resume could not support, and the text is
 * the automatic editor's work instead — so the panel must not call it AI-edited.
 */
export type AIResumeEdit = {
  editedResume: string
  originalResume?: string
  fallback?: boolean
  note?: string
  /** Verified terms that cleared the evidence gate and were sent to the model. */
  effectiveSkills?: string[]
  /** Terms hidden by the honesty guard: no adjacent evidence or no measured lift. */
  skippedSkills?: string[]
  /** Terms with measured lift; these are the only ones with a historical boost. */
  verifiedSkills?: string[]
  /** Cold-start terms with adjacent evidence; advisory and score-neutral. */
  suggestedSkills?: string[]
  /** Terms hidden by the honesty guard. The web client does not list them. */
  omittedSkills?: string[]
  /** True when every editable term is an unvalidated suggestion. */
  coldStart?: boolean
  recommendations?: EditorRecommendation[]
}

export async function editResumeWithAI(input: {
  originalResume: string
  resumeName: string
  missingSkills: string[]
  /** Report PARTIAL terms: related-but-not-exact evidence the model may build on. */
  partialSkills?: string[]
  jobDescription: string
  job?: unknown
}): Promise<AIResumeEdit> {
  const response = await ensureOk(
    await safeFetch(`${API_BASE_URL}/api/edit-resume`, {
      method: 'POST',
      headers: {
        ...getAuthHeaders(),
        'Content-Type': 'application/json',
      },
      body: JSON.stringify(input),
    }),
    'AI editing failed'
  )

  return response.json()
}

export type SuggestionFeedbackAction = 'ACCEPTED' | 'REJECTED' | 'EDITED'

/** The evidence the panel showed when the person made the decision. */
export interface SuggestionFeedbackItem {
  keyword: string
  tier: 'VERIFIED' | 'SUGGESTED'
  sampleSize: number
  observedLift: number | null
  matchedSamples: number
  missingSamples: number
}

/**
 * Records what the person did with the suggestions. This is separate outcome
 * evidence: the backend never counts it as a score-lift sample. Feedback is
 * only stored when the person ticked the optional consent box.
 */
export function recordSuggestionFeedback(input: {
  action: SuggestionFeedbackAction
  consentToTraining: boolean
  jobTitle?: string
  jobCompany?: string
  jobDomain?: string
  jobSeniority?: string
  recommendations: SuggestionFeedbackItem[]
}) {
  return authedRequest<{ recorded: boolean; feedbackRows: number; reason?: string }>(
    '/api/edit-resume/feedback',
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(input),
      // The panel disappears as soon as the person applies or discards the
      // draft. Keep the feedback request alive across that navigation.
      keepalive: true,
    },
    'Could not record suggestion feedback'
  )
}

export async function autoEditResume(input: {
  resumeText: string
  resumeName: string
  job: any
}) {
  const response = await ensureOk(
    await safeFetch(`${API_BASE_URL}/api/edit-resume/auto`, {
      method: 'POST',
      headers: {
        ...getAuthHeaders(),
        'Content-Type': 'application/json',
      },
      body: JSON.stringify(input),
    }),
    'Automatic resume editing failed'
  )

  return response.json()
}

export async function generatePDF(resumeText: string, resumeName: string) {
  const response = await ensureOk(
    await safeFetch(`${API_BASE_URL}/api/generate-pdf`, {
      method: 'POST',
      headers: {
        ...getAuthHeaders(),
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ resumeText, resumeName }),
    }),
    'PDF generation failed'
  )

  return response.blob()
}

export async function generateDOCX(resumeText: string, resumeName: string) {
  const response = await ensureOk(
    await safeFetch(`${API_BASE_URL}/api/generate-docx`, {
      method: 'POST',
      headers: {
        ...getAuthHeaders(),
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ resumeText, resumeName }),
    }),
    'DOCX generation failed'
  )

  return response.blob()
}

export async function getImprovementSuggestions(resume: string, jobDescription: string) {
  const response = await ensureOk(
    await safeFetch(`${API_BASE_URL}/api/improve-suggestions`, {
      method: 'POST',
      headers: {
        ...getAuthHeaders(),
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ resume, jobDescription }),
    }),
    'Failed to get suggestions'
  )

  return response.json()
}

/* -------------------------------------------------------------------------
   Account & tracker
   These endpoints answer with a title ("error") and a sentence ("message").
   The sentence is the useful half on a settings page, so it wins here.
   ------------------------------------------------------------------------- */

export interface AccountProfile {
  id: number
  email: string
  name: string
  emailVerified: boolean
  /** An address waiting for a code; null when no change is pending. */
  pendingEmail?: string | null
  provider: string
  passwordLogin: boolean
  createdAt: string | null
  lastLoginAt: string | null
  /** The Terms/Privacy version accepted at sign-up; null on older accounts. */
  termsVersion?: string | null
  termsAcceptedAt?: string | null
}

async function authedRequest<T>(
  path: string,
  init: RequestInit,
  fallback: string
): Promise<T> {
  const response = await safeFetch(`${API_BASE_URL}${path}`, {
    ...init,
    headers: { ...getAuthHeaders(), ...(init.headers ?? {}) },
  })

  if (response.status === 401) {
    handleUnauthorized()
    throw new Error('Your session ended. Please sign in again.')
  }

  const data = await response.json().catch(() => ({}))
  if (!response.ok) throw new Error(data.message || data.error || fallback)
  return data as T
}

export function getProfile() {
  return authedRequest<AccountProfile>('/api/auth/me', {}, 'Could not load your account')
}

export function updateProfile(name: string) {
  return authedRequest<AccountProfile>(
    '/api/auth/profile',
    {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ name }),
    },
    'Could not save your name'
  )
}

/**
 * Changes the password of the signed-in account. The reply carries a replacement
 * token: this call retires the one it was made with, so the caller has to store
 * the new one or the session it just used is over.
 */
export function changePassword(input: { currentPassword: string; newPassword: string }) {
  return authedRequest<{ message: string; token?: string }>(
    '/api/auth/password',
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(input),
    },
    'Could not change your password'
  )
}

/**
 * Starts an email change. The server sends a code to the proposed address and
 * leaves the current address authoritative until that code is confirmed.
 */
export function requestEmailChange(newEmail: string) {
  return authedRequest<{ message: string; pendingEmail: string }>(
    '/api/auth/email/change',
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ newEmail }),
    },
    'Could not start the email change'
  )
}

/** Confirms the code. The reply carries a replacement token and the new profile. */
export function confirmEmailChange(code: string) {
  return authedRequest<{ message: string; token: string; profile: AccountProfile }>(
    '/api/auth/email/change/confirm',
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ code }),
    },
    'Could not confirm the email change'
  )
}

export function cancelEmailChange() {
  return authedRequest<{ message: string }>(
    '/api/auth/email/change',
    { method: 'DELETE' },
    'Could not cancel the email change'
  )
}

/**
 * Downloads everything the server holds about the signed-in account.
 *
 * <p>Fetched rather than opened as a link so the bearer token goes in the
 * Authorization header instead of the URL. The response is a JSON attachment;
 * the caller decides when to save it.
 */
export async function exportAccountData(): Promise<Blob> {
  const response = await safeFetch(`${API_BASE_URL}/api/auth/account/export`, {
    headers: getAuthHeaders(),
  })
  if (response.status === 401) {
    handleUnauthorized()
    throw new Error('Your session ended. Please sign in again.')
  }
  if (!response.ok) {
    const data = await response.json().catch(() => ({}))
    throw new Error(data.message || data.error || 'Could not export your account data')
  }
  return response.blob()
}

export function deleteAccount(input: { email: string; password?: string }) {
  return authedRequest<{ message: string }>(
    '/api/auth/account',
    {
      method: 'DELETE',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(input),
    },
    'Could not delete your account'
  )
}

/* -------------------------------------------------------------------------
   Entitlement and billing
   The server owns the plan and the Stripe price ids. The browser only asks
   for a redirect URL; it never sends an amount or a plan it invented.
   ---------------------------------------------------------------------- */

export interface Subscription {
  plan: 'FREE' | 'STARTER' | 'PRO'
  status: 'ACTIVE' | 'PAUSED'
  automationEnabled: boolean
  /** When true, prepared packets wait for a person to release them. */
  approvalRequired: boolean
  /** True only when this deployment permits turning the review gate off. */
  unattendedAllowed: boolean
  /** True when Stripe will not renew and the paid period is running out. */
  cancelAtPeriodEnd: boolean
  /** The last moment of the paid billing period, when Stripe reports one. */
  billingPeriodEnd: string | null
  billingManaged: boolean
  monthlyAllowance: number
  used: number
  inFlight: number
  remaining: number
  dailyLimit: number
  dailyUsed: number
  periodStart: string
  periodEnd: string
}

export function getSubscription() {
  return authedRequest<Subscription>('/api/subscription', {}, 'Could not load your plan')
}

export function setAutomation(enabled: boolean, requireApproval?: boolean) {
  return authedRequest<Subscription>(
    '/api/subscription/automation',
    {
      method: 'PATCH',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(
        requireApproval === undefined ? { enabled } : { enabled, requireApproval }
      ),
    },
    'Could not update automation'
  )
}

/* -------------------------------------------------------------------------
   The automation queue
   A task is the server's instruction to the customer's browser. The list is
   safe to show; the packet is fetched only when a drawer opens, because it
   carries a full resume. Reading a task never claims it.
   ---------------------------------------------------------------------- */

export type AutomationTaskState =
  | 'PENDING_APPROVAL'
  | 'QUEUED'
  | 'CLAIMED'
  | 'SUBMITTED'
  | 'FAILED'
  | 'BLOCKED'
  | 'SKIPPED'

export interface AutomationTask {
  id: number
  trackedJobId: number
  jobTitle: string | null
  company: string | null
  jobUrl: string | null
  runId: number | null
  channel: string
  state: AutomationTaskState
  attempts: number
  lastError: string | null
  leaseUntil: string | null
  createdAt: string | null
  updatedAt: string | null
}

export type AnswerSource = 'RESUME' | 'PROFILE' | 'JOB_POSTING' | 'MODEL' | 'USER'

export type QuestionKind =
  | 'PROFILE_FACT'
  | 'ELIGIBILITY'
  | 'FREE_TEXT'
  | 'SENSITIVE'
  | 'LEGAL_ATTESTATION'
  | 'FILE_UPLOAD'
  | 'UNKNOWN'

export interface ApplicationAnswer {
  question: string
  answer: string
  source?: AnswerSource
  evidence?: string[]
  confidence?: number
  questionKind?: QuestionKind
  explicitlyConfirmed?: boolean
  flags?: string[]
  requiresUserReview?: boolean
}

export interface PacketChange {
  kind: string
  before: string
  after: string
  evidence: string | null
  confidence: number
  requiresUserAcceptance: boolean
}

export interface ApplicationPacket {
  trackedJobId: number
  jobTitle: string
  company: string
  location: string | null
  jobUrl: string
  resumeId: number | null
  resumeName: string
  resumeContent: string
  resumeHash: string
  coverLetter: string | null
  answers: ApplicationAnswer[]
  channel: string
  preparedAt: string | null
  changes?: PacketChange[]
  flags?: string[]
  composerVersion?: string | null
  model?: string | null
  promptVersion?: string | null
  tokenCost?: number | null
  composedAt?: string | null
  compositionStatus?: string
  validationViolations?: string[]
}

export type ApplicationRunState =
  | 'PREPARED'
  | 'CONFIRMED'
  | 'SUBMITTED'
  | 'FAILED'
  | 'CANCELLED'

export interface ApplicationRun {
  id: number
  trackedJobId: number
  jobTitle: string
  company: string
  jobUrl: string
  channel: string
  state: ApplicationRunState
  attempt: number
  packetHash: string
  resumeId: number | null
  resumeName: string
  failureReason: string | null
  createdAt: string | null
  confirmedAt: string | null
  submittedAt: string | null
}

export interface ApplicationRunEvent {
  kind:
    | 'PREPARED'
    | 'COMPOSED'
    | 'COMPOSITION_FAILED'
    | 'CONFIRMED'
    | 'USER_EDITED_PACKET'
    | 'SUBMITTED'
    | 'FAILED'
    | 'CANCELLED'
  fromState: ApplicationRunState | null
  toState: ApplicationRunState
  detail: string | null
  at: string | null
}

export interface ApplicationRunDetail {
  run: ApplicationRun
  packet: ApplicationPacket
}

export function listApplications() {
  return authedRequest<ApplicationRun[]>(
    '/api/applications',
    {},
    'Could not load your application history'
  )
}

export function getApplication(id: number) {
  return authedRequest<ApplicationRunDetail>(
    `/api/applications/${id}`,
    {},
    'Could not open that application'
  )
}

export function getApplicationEvents(id: number) {
  return authedRequest<ApplicationRunEvent[]>(
    `/api/applications/${id}/events`,
    {},
    'Could not load that application timeline'
  )
}

export interface AiUsagePeriod {
  attempts: number
  composed: number
  fallbacks: number
  knownTokens: number
  unknownAttempts: number
  estimatedCostMicros: number
}

export interface AiUsageEvent {
  id: number
  runId: number | null
  status: 'COMPOSED' | 'FALLBACK'
  model: string | null
  promptVersion: string | null
  composerVersion: string | null
  tokenCount: number | null
  estimatedCostMicros: number | null
  reason: string | null
  createdAt: string | null
}

export interface AiUsageSummary {
  allTime: AiUsagePeriod
  thisMonth: AiUsagePeriod
  recent: AiUsageEvent[]
}

export function getApplicationCosts() {
  return authedRequest<AiUsageSummary>(
    '/api/applications/costs',
    {},
    'Could not load the AI cost ledger'
  )
}

export interface AutomationTaskDetail {
  task: AutomationTask
  application: ApplicationRunDetail | null
}

export function listAutomationTasks() {
  return authedRequest<AutomationTask[]>('/api/automation/tasks', {}, 'Could not load the automation queue')
}

export function getAutomationTask(id: number) {
  return authedRequest<AutomationTaskDetail>(
    `/api/automation/tasks/${id}`,
    {},
    'Could not open that packet'
  )
}

export function approveAutomationTask(id: number, confirmedAnswers: number[] = []) {
  return authedRequest<AutomationTask>(
    `/api/automation/tasks/${id}/approve`,
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ confirmedAnswers }),
    },
    'Could not approve that packet'
  )
}

export function skipAutomationTask(id: number, reason?: string) {
  return authedRequest<AutomationTask>(
    `/api/automation/tasks/${id}/skip`,
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(reason?.trim() ? { reason } : {}),
    },
    'Could not skip that packet'
  )
}

export function startCheckout(plan: 'STARTER' | 'PRO', period: 'monthly' | 'annual') {
  return authedRequest<{ url: string }>(
    '/api/billing/checkout',
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ plan, period }),
    },
    'Could not start checkout'
  )
}

export function openBillingPortal() {
  return authedRequest<{ url: string }>(
    '/api/billing/portal',
    { method: 'POST' },
    'Could not open the billing portal'
  )
}

export function cancelSubscriptionAtPeriodEnd() {
  return authedRequest<Subscription>(
    '/api/billing/cancel',
    { method: 'POST' },
    'Could not schedule the cancellation'
  )
}

/* -------------------------------------------------------------------------
   The application profile
   The answers the browser executor may repeat on a real form. `complete` is
   the gate: while it is false, automation will not run, and `missing` says
   which answers to give. Nothing here is inferred.
   ---------------------------------------------------------------------- */

export interface ApplicationProfile {
  complete: boolean
  missing: string[]
  email: string
  name: string
  firstName: string | null
  lastName: string | null
  phone: string | null
  location: string | null
  linkedinUrl: string | null
  githubUrl: string | null
  websiteUrl: string | null
  workAuthorized: string | null
  requiresSponsorship: string | null
  salaryExpectation: string | null
  noticePeriod: string | null
  heardAboutUs: string | null
  updatedAt: string | null
}

export type ApplicationProfileInput = Omit<
  ApplicationProfile,
  'complete' | 'missing' | 'email' | 'name' | 'updatedAt'
>

export function getApplicationProfile() {
  return authedRequest<ApplicationProfile>(
    '/api/application-profile',
    {},
    'Could not load your application answers'
  )
}

export function saveApplicationProfile(input: ApplicationProfileInput) {
  return authedRequest<ApplicationProfile>(
    '/api/application-profile',
    {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(input),
    },
    'Could not save your application answers'
  )
}

/* -------------------------------------------------------------------------
   Tracker
   The roles a person is pursuing and the report of each, once scored. Every
   call is authenticated; the backend scopes all of them to the account on the
   token, so an id here can never reach someone else's history.
   ------------------------------------------------------------------------- */

export type TrackerStatus = 'SAVED' | 'APPLIED' | 'INTERVIEWING' | 'OFFER' | 'REJECTED' | 'ARCHIVED'

export interface TrackedJob {
  id: number
  jobTitle: string | null
  company: string | null
  location: string | null
  jobUrl: string | null
  source: string | null
  resumeName: string | null
  overall: number | null
  confidence: number | null
  verdict: string | null
  status: TrackerStatus
  /** When the role was most recently moved into APPLIED, or null. */
  appliedAt: string | null
  /** True when the source labelled the posting an easy apply. */
  easyApply: boolean
  /** The source's posted date, or null when it did not supply one. */
  postedAt: string | null
  notes: string | null
  /** True once a report has been attached and can be opened again. */
  hasReport: boolean
  createdAt: string | null
  updatedAt: string | null
}

export interface TrackedJobDetail {
  job: TrackedJob
  jobDescription: string | null
  report: EvaluationReport | null
}

export type JobSource =
  | 'LIBRARY'
  | 'PASTED'
  | 'EVALUATION'
  | 'SOURCED'
  | 'LINKEDIN'
  | 'INDEED'
  | 'GLASSDOOR'
  | 'JOBSTREET'
  | 'IMPORTED'
  | 'CAPTURED'
  | 'OTHER'

export interface NewTrackedJob {
  jobTitle?: string
  company?: string
  location?: string
  jobUrl?: string
  jobDescription?: string
  source?: JobSource
  easyApply?: boolean
  postedAt?: string
  resumeName?: string
  status?: TrackerStatus
  notes?: string
  report?: EvaluationReport
}

export function listTrackedJobs() {
  return authedRequest<TrackedJob[]>('/api/tracker', {}, 'Could not load your tracker')
}

export function saveTrackedJob(input: NewTrackedJob) {
  return authedRequest<TrackedJob>(
    '/api/tracker',
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(input),
    },
    'Could not save that role'
  )
}

export interface ImportTrackedJobsInput {
  source?: JobSource
  jobs: NewTrackedJob[]
}

export interface ImportTrackedJobsResult {
  total: number
  created: number
  updated: number
  failed: number
  errors: string[]
}

export function importTrackedJobs(input: ImportTrackedJobsInput) {
  return authedRequest<ImportTrackedJobsResult>(
    '/api/tracker/import',
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(input),
    },
    'Could not import those roles'
  )
}

export function getTrackedJob(id: number) {
  return authedRequest<TrackedJobDetail>(`/api/tracker/${id}`, {}, 'Could not open that saved role')
}

export function updateTrackedJob(id: number, input: { status: TrackerStatus; notes?: string }) {
  return authedRequest<TrackedJob>(
    `/api/tracker/${id}`,
    {
      method: 'PATCH',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(input),
    },
    'Could not update that role'
  )
}

export function deleteTrackedJob(id: number) {
  return authedRequest<{ message: string }>(
    `/api/tracker/${id}`,
    { method: 'DELETE' },
    'Could not remove that role'
  )
}

/* -------------------------------------------------------------------------
   Resume versions
   The account keeps the text an evaluation, a sourced role or an application
   should use. The newest version is the current one; saving identical text is
   a no-op, so a version really is a change.
   ------------------------------------------------------------------------- */

export interface ResumeSummary {
  id: number
  name: string
  contentHash: string
  characters: number
  current: boolean
  createdAt: string | null
}

export interface ResumeVersion {
  id: number
  name: string
  content: string
  contentHash: string
  createdAt: string | null
}

export function listResumes() {
  return authedRequest<ResumeSummary[]>('/api/resumes', {}, 'Could not load your resumes')
}

export function getResume(id: number) {
  return authedRequest<ResumeVersion>(`/api/resumes/${id}`, {}, 'Could not open that resume')
}

/**
 * Returns whether a row was actually written. A 200 means the text matched the
 * current version; the UI can say so rather than pretending a new version was
 * created.
 */
export async function saveResume(input: { name?: string; content: string }) {
  const response = await ensureOk(
    await safeFetch(`${API_BASE_URL}/api/resumes`, {
      method: 'POST',
      headers: {
        ...getAuthHeaders(),
        'Content-Type': 'application/json',
      },
      body: JSON.stringify(input),
    }),
    'Could not save your resume'
  )
  const resume = (await response.json()) as ResumeVersion
  return { resume, created: response.status === 201 }
}

export function deleteResume(id: number) {
  return authedRequest<{ message: string }>(
    `/api/resumes/${id}`,
    { method: 'DELETE' },
    'Could not remove that resume'
  )
}

/* -------------------------------------------------------------------------
   Sourcing
   Public postings read from employers' own applicant tracking systems. The
   feed is shared; the match decisions and the tracker rows are the account's.
   Saving or matching always scores against the stored resume first, so a role
   reaches the tracker with a real report rather than an unlabelled number.
   ------------------------------------------------------------------------- */

export type SourcingProvider =
  | 'greenhouse'
  | 'lever'
  | 'ashby'
  | 'remoteok'
  | 'remotive'
  | 'arbeitnow'
  | 'adzuna'
  | 'jooble'
  | 'careerjet'
export type SourcingWorkMode = 'REMOTE' | 'HYBRID' | 'ONSITE'
export type SourcingSalaryPeriod = 'YEAR' | 'MONTH' | 'WEEK' | 'DAY' | 'HOUR'

export interface SourcedJob {
  id: number
  provider: SourcingProvider
  board: string
  company: string
  title: string
  location: string | null
  jobUrl: string
  department: string | null
  employmentType: string | null
  remote: boolean | null
  /** Derived by the server: REMOTE, HYBRID, ONSITE, or null when unclear. */
  workMode: SourcingWorkMode | null
  /*
   The provider's own salary sentence, shown as written. The numeric fields are
   only filled when the provider stated a currency and a pay period, so a
   posting that says "Competitive" has text and no numbers.
   */
  salaryText: string | null
  salaryMin: number | null
  salaryMax: number | null
  /** ISO 4217 code, or null when the posting did not name one. */
  salaryCurrency: string | null
  /** YEAR, MONTH, WEEK, DAY or HOUR; null when the posting did not say. */
  salaryPeriod: SourcingSalaryPeriod | null
  /*
   The stated range as a yearly figure, for comparison only. It is arithmetic
   from the stated period (hourly × 2080, monthly × 12), never a currency
   conversion: a GBP range is only compared with a GBP filter.
   */
  salaryAnnualMin: number | null
  salaryAnnualMax: number | null
  postedAt: string | null
  firstSeenAt: string | null
  lastSeenAt: string | null
  /** True when this account has a tracker row for the posting. */
  saved: boolean
  trackedJobId: number | null
  matchStatus: 'SAVED' | 'SKIPPED' | null
  matchScore: number | null
}

export interface SourcedJobDetail {
  job: SourcedJob
  description: string | null
  matchReason: string | null
  active: boolean
  /** True when this account reported the posting as closed. */
  reportedExpired: boolean
}

export interface SourcedJobPage {
  items: SourcedJob[]
  page: number
  limit: number
  total: number
  hasMore: boolean
}

export interface SourcingRefreshResult {
  startedAt: string
  finishedAt: string
  boardsAttempted: number
  boardsSucceeded: number
  jobsSeen: number
  jobsCreated: number
  jobsUpdated: number
  jobsDeactivated: number
  activeJobs: number
  durationMs: number
  errors: string[]
}

export interface SourcingStatus {
  enabled: boolean
  schedulerEnabled: boolean
  refreshing: boolean
  boards: string[]
  activeJobs: number
  savedMatches: number
  skippedMatches: number
  remainingUnmatched: number
  hasResume: boolean
  lastRefresh: SourcingRefreshResult | null
}

export interface SourcingMatchResult {
  considered: number
  saved: number
  skipped: number
  failed: number
  minOverall: number
  resumeName: string
  remainingUnmatched: number
  finishedAt: string
  messages: string[]
}

export interface SaveSourcedJobResult {
  sourcedJobId: number
  created: boolean
  job: TrackedJob
}

export function listSourcedJobs(input: {
  q?: string
  provider?: SourcingProvider | ''
  location?: string
  workMode?: SourcingWorkMode | ''
  postedWithinDays?: number | ''
  salaryOnly?: boolean
  minSalary?: number | ''
  salaryCurrency?: string
  page?: number
  limit?: number
} = {}) {
  const params = new URLSearchParams()
  if (input.q?.trim()) params.set('q', input.q.trim())
  if (input.provider) params.set('provider', input.provider)
  if (input.location?.trim()) params.set('location', input.location.trim())
  if (input.workMode) params.set('workMode', input.workMode)
  if (input.postedWithinDays) params.set('postedWithinDays', String(input.postedWithinDays))
  if (input.salaryOnly) params.set('salaryOnly', 'true')
  if (input.minSalary) {
    params.set('minSalary', String(input.minSalary))
    // The server rejects a floor without a currency rather than compare
    // across currencies; sending the pair keeps that rule in one place.
    if (input.salaryCurrency) params.set('salaryCurrency', input.salaryCurrency)
  } else if (input.salaryCurrency) {
    params.set('salaryCurrency', input.salaryCurrency)
  }
  params.set('page', String(input.page ?? 0))
  params.set('limit', String(input.limit ?? 30))
  return authedRequest<SourcedJobPage>(
    `/api/sourcing/jobs?${params.toString()}`,
    {},
    'Could not load sourced roles'
  )
}

export function getSourcedJob(id: number) {
  return authedRequest<SourcedJobDetail>(`/api/sourcing/jobs/${id}`, {}, 'Could not open that posting')
}

export function saveSourcedJob(id: number) {
  return authedRequest<SaveSourcedJobResult>(
    `/api/sourcing/jobs/${id}/save`,
    { method: 'POST' },
    'Could not save that posting'
  )
}

/**
 * Says a posting looks closed.
 *
 * <p>The report is account-scoped: it hides the posting from this account's
 * feed and scoring, but it does not close it for everyone. The board's own
 * refresh is what deactivates a posting that has really gone.
 */
export function reportSourcedJobExpired(id: number) {
  return authedRequest<{ ok: boolean }>(
    `/api/sourcing/jobs/${id}/report-expired`,
    { method: 'POST' },
    'Could not report that posting'
  )
}

export function undoSourcedJobExpired(id: number) {
  return authedRequest<{ ok: boolean }>(
    `/api/sourcing/jobs/${id}/report-expired`,
    { method: 'DELETE' },
    'Could not undo that report'
  )
}

export function matchSourcedJobs(input: {
  limit?: number
  minOverall?: number
  rescoreSkipped?: boolean
} = {}) {
  return authedRequest<SourcingMatchResult>(
    '/api/sourcing/match',
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(input),
    },
    'Could not match sourced roles'
  )
}

export function refreshSourcing() {
  return authedRequest<SourcingRefreshResult>(
    '/api/sourcing/refresh',
    { method: 'POST' },
    'Could not refresh the sourcing boards'
  )
}

export function getSourcingStatus() {
  return authedRequest<SourcingStatus>('/api/sourcing/status', {}, 'Could not load sourcing status')
}

/* -------------------------------------------------------------------------
   Saved searches and the email digest
   A saved search is the feed query the person is looking at, given a name.
   The digest is one email per account, and only for searches that found
   something new. These calls mirror the feed's parameters so the two paths
   cannot drift.
   ------------------------------------------------------------------------- */

export interface SavedSearch {
  id: number
  name: string
  /** The words as typed, not the server's LIKE pattern. */
  query: string | null
  provider: SourcingProvider | null
  location: string | null
  workMode: SourcingWorkMode | null
  postedWithinDays: number | null
  salaryOnly: boolean
  minSalary: number | null
  salaryCurrency: string | null
  /** False keeps the view and stops the email. */
  digestEnabled: boolean
  /** When this search was last included in a delivered email. */
  lastDigestAt: string | null
  createdAt: string
}

export interface SaveSavedSearchInput {
  name: string
  query?: string
  provider?: SourcingProvider | ''
  location?: string
  workMode?: SourcingWorkMode | ''
  postedWithinDays?: number | ''
  salaryOnly?: boolean
  minSalary?: number | ''
  salaryCurrency?: string
  digestEnabled?: boolean
}

export function listSavedSearches() {
  return authedRequest<SavedSearch[]>(
    '/api/saved-searches',
    {},
    'Could not load your saved searches'
  )
}

export function createSavedSearch(input: SaveSavedSearchInput) {
  return authedRequest<SavedSearch>(
    '/api/saved-searches',
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(input),
    },
    'Could not save that search'
  )
}

export function updateSavedSearch(id: number, input: SaveSavedSearchInput) {
  return authedRequest<SavedSearch>(
    `/api/saved-searches/${id}`,
    {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(input),
    },
    'Could not update that saved search'
  )
}

export async function deleteSavedSearch(id: number) {
  await authedRequest<unknown>(
    `/api/saved-searches/${id}`,
    { method: 'DELETE' },
    'Could not delete that saved search'
  )
}

/**
 * Turns one saved search's email off from the link in a digest.
 *
 * <p>This is the only saved-search call with no account token: the random
 * token in the URL is the capability. It is a POST so a mail scanner that
 * prefetches links cannot disable the email by itself; the page named in the
 * email calls it when the person clicks.
 */
export async function unsubscribeFromDigest(token: string) {
  const params = new URLSearchParams({ token })
  const response = await safeFetch(
    `${API_BASE_URL}/api/saved-searches/digest/unsubscribe?${params.toString()}`,
    { method: 'POST' }
  )
  const data = await response.json().catch(() => ({}))
  if (!response.ok) {
    throw new Error(data.message || data.error || 'Could not turn off that email')
  }
  return data as { ok?: boolean }
}

/* -------------------------------------------------------------------------
   Writing from a report
   A cover letter and an interview sheet, both derived from a finished
   evaluation. Neither is written by a model: every claim they make is a line
   the resume already contains, which is why they need no provider and are
   available on every account.
   ------------------------------------------------------------------------- */

export interface CoverLetterDraft {
  letter: string
  /** The requirement / resume-line pairs the letter is built from, in letter order. */
  grounding: EvidenceRow[]
  /** Requirements the posting states that nothing in the resume answers. */
  omitted: string[]
  notes: string[]
}

export interface InterviewQuestion {
  question: string
  /** The posting line the question was framed from, so the framing can be checked. */
  requirement: string
  evidence: string | null
  readiness: 'covered' | 'open'
  note: string
}

export interface InterviewSheet {
  questions: InterviewQuestion[]
  notes: string[]
}

export function draftCoverLetter(input: { report: EvaluationReport; candidateName?: string }) {
  return authedRequest<CoverLetterDraft>(
    '/api/cover-letter',
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(input),
    },
    'Could not draft the cover letter'
  )
}

export function prepareInterview(report: EvaluationReport) {
  return authedRequest<InterviewSheet>(
    '/api/interview-prep',
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ report }),
    },
    'Could not prepare the interview questions'
  )
}
