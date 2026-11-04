import { useEffect, useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import {
  cancelEmailChange,
  changePassword,
  confirmEmailChange,
  deleteAccount,
  deleteResume,
  exportAccountData,
  getApplicationProfile,
  getProfile,
  getResume,
  listResumes,
  requestEmailChange,
  saveApplicationProfile,
  saveResume,
  updateProfile,
  type AccountProfile,
  type ApplicationProfile,
  type ApplicationProfileInput,
  type ResumeSummary,
} from '../lib/api'
import { clearSession, readUser, writeToken, writeUser } from '../lib/session'
import {
  analyticsConfigured,
  analyticsConsent,
  setAnalyticsConsent,
  type AnalyticsConsent as AnalyticsChoice,
} from '../lib/analytics'

type Tone = 'ok' | 'error' | 'info'

interface Note {
  tone: Tone
  text: string
}

const EMPTY_ANSWERS: ApplicationProfileInput = {
  firstName: '',
  lastName: '',
  phone: '',
  location: '',
  linkedinUrl: '',
  githubUrl: '',
  websiteUrl: '',
  workAuthorized: '',
  requiresSponsorship: '',
  salaryExpectation: '',
  noticePeriod: '',
  heardAboutUs: '',
}

/**
 * A blank profile produces blank fields. The account's display name is not a
 * legal first name, and guessing where the split falls would put a handle on an
 * employer's form. The customer fills these in once, deliberately.
 */
function answersFrom(profile: ApplicationProfile | null): ApplicationProfileInput {
  return {
    firstName: profile?.firstName ?? '',
    lastName: profile?.lastName ?? '',
    phone: profile?.phone ?? '',
    location: profile?.location ?? '',
    linkedinUrl: profile?.linkedinUrl ?? '',
    githubUrl: profile?.githubUrl ?? '',
    websiteUrl: profile?.websiteUrl ?? '',
    workAuthorized: profile?.workAuthorized ?? '',
    requiresSponsorship: profile?.requiresSponsorship ?? '',
    salaryExpectation: profile?.salaryExpectation ?? '',
    noticePeriod: profile?.noticePeriod ?? '',
    heardAboutUs: profile?.heardAboutUs ?? '',
  }
}

function Status({ note }: { note: Note }) {
  return (
    <p className={`status ${note.tone}`} role="status">
      <span>{note.text}</span>
    </p>
  )
}

function initials(profile: Pick<AccountProfile, 'name' | 'email'>) {
  const source = (profile.name || profile.email || '?').trim()
  const parts = source.split(/[\s.@_-]+/).filter(Boolean)
  return (parts[0]?.[0] ?? '?').toUpperCase() + (parts[1]?.[0] ?? '').toUpperCase()
}

function providerLabel(provider: string) {
  switch (provider.toUpperCase()) {
    case 'GOOGLE':
      return 'Google'
    case 'GITHUB':
      return 'GitHub'
    case 'LOCAL':
      return 'Email and password'
    default:
      return provider
  }
}

/** The API sends a local date-time with no zone; rendering it as local is right. */
function formatStamp(value: string | null) {
  if (!value) return 'Not recorded'
  // Drop sub-second precision: the spec allows three fraction digits, and engines
  // disagree beyond that, so trimming keeps the parse identical everywhere.
  const date = new Date(value.replace(/\.\d+$/, ''))
  if (Number.isNaN(date.getTime())) return 'Not recorded'
  return date.toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' })
}

export default function Account() {
  const navigate = useNavigate()

  const [profile, setProfile] = useState<AccountProfile | null>(null)
  const [loadError, setLoadError] = useState('')

  const [name, setName] = useState('')
  const [nameNote, setNameNote] = useState<Note | null>(null)
  const [savingName, setSavingName] = useState(false)

  const [currentPassword, setCurrentPassword] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [passwordNote, setPasswordNote] = useState<Note | null>(null)
  const [savingPassword, setSavingPassword] = useState(false)

  const [newEmail, setNewEmail] = useState('')
  const [emailCode, setEmailCode] = useState('')
  const [emailNote, setEmailNote] = useState<Note | null>(null)
  const [savingEmail, setSavingEmail] = useState(false)

  const [confirmEmail, setConfirmEmail] = useState('')
  const [deletePassword, setDeletePassword] = useState('')
  const [deleteNote, setDeleteNote] = useState<Note | null>(null)
  const [deleting, setDeleting] = useState(false)

  const [exporting, setExporting] = useState(false)
  const [exportNote, setExportNote] = useState<Note | null>(null)
  const [analyticsChoice, setAnalyticsChoice] = useState<AnalyticsChoice | null>(() =>
    analyticsConsent()
  )

  const [answers, setAnswers] = useState<ApplicationProfileInput>(EMPTY_ANSWERS)
  const [answersStatus, setAnswersStatus] = useState<ApplicationProfile | null>(null)
  const [answersNote, setAnswersNote] = useState<Note | null>(null)
  const [savingAnswers, setSavingAnswers] = useState(false)

  const [resumes, setResumes] = useState<ResumeSummary[]>([])
  const [resumeName, setResumeName] = useState('')
  const [resumeText, setResumeText] = useState('')
  const [resumeNote, setResumeNote] = useState<Note | null>(null)
  const [resumeLoading, setResumeLoading] = useState(true)
  const [savingResume, setSavingResume] = useState(false)
  const [resumeBusyId, setResumeBusyId] = useState<number | null>(null)
  const [resumeEditorOpen, setResumeEditorOpen] = useState(false)

  useEffect(() => {
    void load()
    void loadResumes()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  // Links from Sourcing point at #resume. React Router changes the history but
  // does not scroll for us, and the section only exists once the profile loads.
  useEffect(() => {
    if (!profile || !window.location.hash) return
    document.getElementById(window.location.hash.slice(1))?.scrollIntoView({ block: 'start' })
  }, [profile])

  async function load() {
    setLoadError('')
    try {
      const data = await getProfile()
      setProfile(data)
      setName(data.name)
    } catch (error) {
      setLoadError(error instanceof Error ? error.message : 'Could not load your account')
      return
    }

    // A failure here must not hide the rest of the account: the profile is a
    // separate record, and the page is still usable without it.
    try {
      const application = await getApplicationProfile()
      setAnswersStatus(application)
      setAnswers(answersFrom(application))
    } catch (error) {
      setAnswersNote({
        tone: 'error',
        text: error instanceof Error ? error.message : 'Could not load your application answers',
      })
    }
  }

  function message(error: unknown, fallback: string) {
    return error instanceof Error ? error.message : fallback
  }

  async function handleRename(event: FormEvent) {
    event.preventDefault()
    if (!profile) return

    const trimmed = name.trim()
    if (!trimmed) {
      setNameNote({ tone: 'error', text: 'A name is required.' })
      return
    }
    if (trimmed === profile.name) {
      setNameNote({ tone: 'info', text: 'That is already the name on this account.' })
      return
    }

    setSavingName(true)
    setNameNote(null)
    try {
      const updated = await updateProfile(trimmed)
      setProfile(updated)
      setName(updated.name)
      writeUser({ ...(readUser() ?? {}), name: updated.name, email: updated.email })
      setNameNote({ tone: 'ok', text: 'Name saved.' })
    } catch (error) {
      setNameNote({ tone: 'error', text: message(error, 'Could not save your name') })
    } finally {
      setSavingName(false)
    }
  }

  async function handlePasswordChange(event: FormEvent) {
    event.preventDefault()
    if (!profile) return

    if (newPassword.length < 8) {
      setPasswordNote({ tone: 'error', text: 'The new password needs at least 8 characters.' })
      return
    }
    // 72 is the server's ceiling, and it is BCrypt's: bytes past it are ignored,
    // so a longer password would not be the password the person thinks it is.
    // Saying so here is kinder than a round trip that comes back as a 400.
    if (newPassword.length > 72) {
      setPasswordNote({ tone: 'error', text: 'The new password can be at most 72 characters.' })
      return
    }
    if (newPassword !== confirmPassword) {
      setPasswordNote({ tone: 'error', text: 'The two new passwords do not match.' })
      return
    }

    setSavingPassword(true)
    setPasswordNote(null)
    try {
      const result = await changePassword({ currentPassword, newPassword })

      // The change retired the token this page was holding, so the replacement
      // the server just sent has to be kept — otherwise signing out this browser
      // is the next thing that happens, and it would look like a bug.
      if (result.token) writeToken(result.token)

      setCurrentPassword('')
      setNewPassword('')
      setConfirmPassword('')
      setPasswordNote({ tone: 'ok', text: result.message || 'Password updated.' })
    } catch (error) {
      setPasswordNote({ tone: 'error', text: message(error, 'Could not change your password') })
    } finally {
      setSavingPassword(false)
    }
  }

  async function handleEmailRequest(event: FormEvent) {
    event.preventDefault()
    if (!profile) return

    const candidate = newEmail.trim()
    if (!candidate) {
      setEmailNote({ tone: 'error', text: 'Enter the address you want to use.' })
      return
    }
    if (candidate.toLowerCase() === profile.email.toLowerCase()) {
      setEmailNote({ tone: 'info', text: 'That is already the address on this account.' })
      return
    }

    setSavingEmail(true)
    setEmailNote(null)
    try {
      const result = await requestEmailChange(candidate)
      setProfile({ ...profile, pendingEmail: result.pendingEmail })
      setNewEmail('')
      setEmailCode('')
      setEmailNote({ tone: 'ok', text: result.message })
    } catch (error) {
      setEmailNote({ tone: 'error', text: message(error, 'Could not start the email change') })
    } finally {
      setSavingEmail(false)
    }
  }

  async function handleEmailConfirm(event: FormEvent) {
    event.preventDefault()
    if (!profile) return

    if (!emailCode.trim()) {
      setEmailNote({ tone: 'error', text: 'Enter the code from your new inbox.' })
      return
    }

    setSavingEmail(true)
    setEmailNote(null)
    try {
      const result = await confirmEmailChange(emailCode.trim())
      if (result.token) writeToken(result.token)
      writeUser({ ...(readUser() ?? {}), email: result.profile.email })
      setProfile(result.profile)
      setEmailCode('')
      setEmailNote({ tone: 'ok', text: result.message })
    } catch (error) {
      setEmailNote({ tone: 'error', text: message(error, 'Could not confirm the email change') })
    } finally {
      setSavingEmail(false)
    }
  }

  async function handleEmailCancel() {
    setSavingEmail(true)
    setEmailNote(null)
    try {
      await cancelEmailChange()
      const updated = await getProfile()
      setProfile(updated)
      setEmailCode('')
      setEmailNote({ tone: 'info', text: 'Pending email change cancelled.' })
    } catch (error) {
      setEmailNote({ tone: 'error', text: message(error, 'Could not cancel the email change') })
    } finally {
      setSavingEmail(false)
    }
  }

  async function handleDelete(event: FormEvent) {
    event.preventDefault()
    if (!profile) return

    setDeleting(true)
    setDeleteNote(null)
    try {
      await deleteAccount({
        email: confirmEmail.trim(),
        password: profile.passwordLogin ? deletePassword : undefined,
      })
      clearSession()
      navigate('/', { replace: true })
    } catch (error) {
      setDeleteNote({ tone: 'error', text: message(error, 'Could not delete the account') })
      setDeleting(false)
    }
  }

  async function handleExport() {
    setExporting(true)
    setExportNote(null)
    try {
      const blob = await exportAccountData()
      const url = URL.createObjectURL(blob)
      const link = document.createElement('a')
      link.href = url
      link.download = `pelagic-account-${new Date().toISOString().slice(0, 10)}.json`
      document.body.appendChild(link)
      link.click()
      link.remove()
      URL.revokeObjectURL(url)
      setExportNote({ tone: 'ok', text: 'Your data was downloaded.' })
    } catch (error) {
      setExportNote({ tone: 'error', text: message(error, 'Could not export your account data') })
    } finally {
      setExporting(false)
    }
  }

  function chooseAnalytics(granted: boolean) {
    setAnalyticsConsent(granted)
    setAnalyticsChoice(granted ? 'granted' : 'denied')
  }

  async function handleAnswersSave(event: FormEvent) {
    event.preventDefault()
    setSavingAnswers(true)
    setAnswersNote(null)
    try {
      const saved = await saveApplicationProfile(answers)
      setAnswersStatus(saved)
      setAnswers(answersFrom(saved))
      setAnswersNote({
        tone: 'ok',
        text: saved.complete
          ? 'Saved. The extension can use these answers.'
          : `Saved. Still needed: ${saved.missing.join(', ')}.`,
      })
    } catch (error) {
      setAnswersNote({ tone: 'error', text: message(error, 'Could not save your application answers') })
    } finally {
      setSavingAnswers(false)
    }
  }

  function setAnswer(field: keyof ApplicationProfileInput, value: string) {
    setAnswers((current) => ({ ...current, [field]: value }))
  }

  async function loadResumes() {
    setResumeLoading(true)
    try {
      const versions = await listResumes()
      setResumes(versions)
      if (versions.length === 0) setResumeEditorOpen(true)
    } catch (error) {
      setResumeNote({
        tone: 'error',
        text: error instanceof Error ? error.message : 'Could not load your resumes',
      })
    } finally {
      setResumeLoading(false)
    }
  }

  async function handleResumeSave(event: FormEvent) {
    event.preventDefault()
    if (!resumeText.trim()) {
      setResumeNote({ tone: 'error', text: 'Paste the resume text before saving a version.' })
      return
    }

    setSavingResume(true)
    setResumeNote(null)
    try {
      const result = await saveResume({
        name: resumeName.trim() || undefined,
        content: resumeText,
      })
      setResumeName(result.resume.name)
      setResumeText(result.resume.content)
      setResumeNote({
        tone: 'ok',
        text: result.created
          ? 'Saved as the current version. Sourcing and the extension will use this text.'
          : 'That text is already the current version, so no new version was written.',
      })
      await loadResumes()
    } catch (error) {
      setResumeNote({ tone: 'error', text: message(error, 'Could not save your resume') })
    } finally {
      setSavingResume(false)
    }
  }

  async function openResume(id: number) {
    setResumeBusyId(id)
    setResumeNote(null)
    try {
      const version = await getResume(id)
      setResumeName(version.name)
      setResumeText(version.content)
      setResumeEditorOpen(true)
      const isCurrent = resumes.find((item) => item.id === id)?.current
      setResumeNote({
        tone: 'info',
        text: isCurrent
          ? 'Loaded the current version. Edit it and save to write a new one.'
          : 'Loaded an older version. Saving it will make that text current again.',
      })
    } catch (error) {
      setResumeNote({ tone: 'error', text: message(error, 'Could not open that resume') })
    } finally {
      setResumeBusyId(null)
    }
  }

  async function removeResume(id: number) {
    if (!window.confirm('Remove this resume version? Applications already prepared keep their frozen copy.')) {
      return
    }
    setResumeBusyId(id)
    setResumeNote(null)
    try {
      await deleteResume(id)
      await loadResumes()
      setResumeNote({
        tone: 'ok',
        text: 'Resume version removed. The newest remaining version is current.',
      })
    } catch (error) {
      setResumeNote({ tone: 'error', text: message(error, 'Could not remove that resume') })
    } finally {
      setResumeBusyId(null)
    }
  }

  function handleSignOut() {
    clearSession()
    navigate('/')
  }

  const emailConfirmed =
    !!profile && confirmEmail.trim().toLowerCase() === profile.email.toLowerCase()

  return (
    <div className="page">
      <div className="page-head">
        <p className="eyebrow">Account</p>
        <h1>The account, and the session behind it.</h1>
        <p className="lede">
          Everything on this page is server-side and tied to your email — the rename, the password and
          the delete all hit the API. Nothing here is a mock, and nothing leaves this browser unless you
          press the button.
        </p>
      </div>

      {!profile && !loadError && <p className="meta">Loading your account…</p>}

      {loadError && (
        <div className="stack" style={{ maxWidth: '34rem' }}>
          <div className="status error" role="status">
            <span>{loadError}</span>
          </div>
          <div className="row">
            <button type="button" className="btn ghost sm" onClick={() => void load()}>
              Try again
            </button>
          </div>
        </div>
      )}

      {profile && (
        <div className="settings">
          <aside className="settings-nav">
            <div className="settings-ident">
              <span className="avatar" aria-hidden="true">
                {initials(profile)}
              </span>
              <div>
                <strong>{profile.name || profile.email}</strong>
                <span className="meta">{profile.email}</span>
              </div>
            </div>
            <nav aria-label="Account sections">
              <a href="#profile">Profile</a>
              <a href="#email">Email</a>
              <a href="#resume">Resume</a>
              <a href="#applications">Application answers</a>
              <a href="#password">Password</a>
              <a href="#session">Session</a>
              <a href="#data">Your data</a>
              {analyticsConfigured() && <a href="#analytics">Analytics</a>}
              <a href="#danger">Delete account</a>
            </nav>
            <p className="meta settings-note">
              {profile.emailVerified ? 'Email verified' : 'Email not verified'} ·{' '}
              {providerLabel(profile.provider)}
            </p>
          </aside>

          <div className="settings-panels">
            <section id="profile" className="settings-panel">
              <header className="settings-head">
                <h2>Profile</h2>
                <p className="meta">The name is what the workspace greets you with. Email changes are
                  confirmed by a code sent to the new address.</p>
              </header>

              <form className="settings-form" onSubmit={handleRename} noValidate>
                <label className="field">
                  <span>Name</span>
                  <input
                    type="text"
                    value={name}
                    maxLength={120}
                    autoComplete="name"
                    onChange={(event) => setName(event.target.value)}
                  />
                </label>
                <div className="row">
                  <button type="submit" className="btn" disabled={savingName}>
                    {savingName ? 'Saving…' : 'Save name'}
                  </button>
                </div>
                {nameNote && <Status note={nameNote} />}
              </form>

              <dl className="kv">
                <div>
                  <dt>Email</dt>
                  <dd>
                    {profile.email}
                    {profile.emailVerified && <span className="tag good-tag">Verified</span>}
                  </dd>
                </div>
                <div>
                  <dt>Sign-in</dt>
                  <dd>
                    {providerLabel(profile.provider)}
                    {profile.passwordLogin ? ' · password on file' : ' · no password on file'}
                  </dd>
                </div>
                <div>
                  <dt>Member since</dt>
                  <dd className="tnum">{formatStamp(profile.createdAt)}</dd>
                </div>
                <div>
                  <dt>Last sign-in</dt>
                  <dd className="tnum">{formatStamp(profile.lastLoginAt)}</dd>
                </div>
              </dl>
            </section>

            <section id="email" className="settings-panel">
              <header className="settings-head">
                <h2>Email</h2>
                <p className="meta">
                  The current address keeps working until the new one proves it can receive a code.
                  A notice also goes to the old inbox after the change, so a silent takeover is harder.
                </p>
              </header>

              {profile.pendingEmail ? (
                <form className="settings-form" onSubmit={handleEmailConfirm} noValidate>
                  <p className="note">
                    Waiting on <strong>{profile.pendingEmail}</strong>. Enter the six-digit code
                    from that inbox. Until then, {profile.email} remains the account address.
                  </p>
                  <label className="field">
                    <span>Code from the new inbox</span>
                    <input
                      type="text"
                      inputMode="numeric"
                      autoComplete="one-time-code"
                      maxLength={12}
                      value={emailCode}
                      onChange={(event) => setEmailCode(event.target.value)}
                    />
                  </label>
                  <div className="row">
                    <button type="submit" className="btn" disabled={savingEmail}>
                      {savingEmail ? 'Confirming…' : 'Confirm new email'}
                    </button>
                    <button
                      type="button"
                      className="btn quiet"
                      disabled={savingEmail}
                      onClick={() => void handleEmailCancel()}
                    >
                      Cancel change
                    </button>
                  </div>
                  {emailNote && <Status note={emailNote} />}
                </form>
              ) : (
                <form className="settings-form" onSubmit={handleEmailRequest} noValidate>
                  <label className="field">
                    <span>New email address</span>
                    <input
                      type="email"
                      value={newEmail}
                      autoComplete="email"
                      maxLength={255}
                      placeholder={profile.email}
                      onChange={(event) => setNewEmail(event.target.value)}
                    />
                  </label>
                  <div className="row">
                    <button type="submit" className="btn" disabled={savingEmail}>
                      {savingEmail ? 'Sending…' : 'Send confirmation code'}
                    </button>
                    <span className="meta">One code, ten minutes, sent to the new address.</span>
                  </div>
                  {emailNote && <Status note={emailNote} />}
                </form>
              )}
            </section>

            <section id="resume" className="settings-panel">
              <header className="settings-head">
                <h2>Resume</h2>
                <p className="meta">
                  The newest version is the text sourcing and the browser extension use. Every save
                  keeps the previous text as a version, so an application sent yesterday still points
                  at the resume it actually used.
                </p>
              </header>

              {resumeLoading && <p className="meta">Loading resume versions…</p>}

              {!resumeLoading && resumes.length === 0 && (
                <p className="note">
                  No resume on file yet. Paste one below before asking Pelagic to score sourced roles.
                </p>
              )}

              {resumes.length > 0 && (
                <div className="resume-list">
                  {resumes.map((version) => (
                    <div className="resume-version" key={version.id}>
                      <div>
                        <strong>{version.name}</strong>
                        <span className="meta">
                          {version.characters.toLocaleString()} characters · {formatStamp(version.createdAt)}
                        </span>
                      </div>
                      <div className="row">
                        {version.current && <span className="pill saved">Current</span>}
                        <button
                          type="button"
                          className="btn ghost sm"
                          disabled={resumeBusyId !== null}
                          onClick={() => void openResume(version.id)}
                        >
                          {resumeBusyId === version.id ? 'Opening…' : 'Open'}
                        </button>
                        <button
                          type="button"
                          className="btn quiet sm"
                          disabled={resumeBusyId !== null}
                          onClick={() => void removeResume(version.id)}
                        >
                          Remove
                        </button>
                      </div>
                    </div>
                  ))}
                </div>
              )}

              {!resumeEditorOpen ? (
                <div className="row">
                  <button
                    type="button"
                    className="btn"
                    onClick={() => {
                      setResumeName('')
                      setResumeText('')
                      setResumeEditorOpen(true)
                      setResumeNote(null)
                    }}
                  >
                    {resumes.length === 0 ? 'Add a resume' : 'Add a new version'}
                  </button>
                  {resumes[0] && (
                    <button
                      type="button"
                      className="btn ghost"
                      onClick={() => void openResume(resumes[0].id)}
                    >
                      Edit the current text
                    </button>
                  )}
                </div>
              ) : (
                <form className="settings-form resume-form" onSubmit={handleResumeSave} noValidate>
                  <label className="field">
                    <span>Version name</span>
                    <input
                      type="text"
                      value={resumeName}
                      maxLength={255}
                      placeholder="e.g. priya-raman-ml-2026.txt"
                      onChange={(event) => setResumeName(event.target.value)}
                    />
                  </label>
                  <label className="field">
                    <span>Resume text</span>
                    <textarea
                      rows={12}
                      maxLength={100000}
                      value={resumeText}
                      placeholder="Paste the plain text of your resume. Keep the dates and titles you can defend."
                      onChange={(event) => setResumeText(event.target.value)}
                    />
                  </label>
                  <div className="row">
                    <button type="submit" className="btn" disabled={savingResume}>
                      {savingResume ? 'Saving…' : 'Save version'}
                    </button>
                    <button
                      type="button"
                      className="btn ghost"
                      onClick={() => setResumeEditorOpen(false)}
                    >
                      Close
                    </button>
                    <span className="meta">
                      {resumeText.length.toLocaleString()} / 100,000 characters
                    </span>
                  </div>
                  {resumeNote && <Status note={resumeNote} />}
                </form>
              )}
              {!resumeEditorOpen && resumeNote && <Status note={resumeNote} />}
            </section>

            <section id="applications" className="settings-panel">
              <header className="settings-head">
                <h2>Application answers</h2>
                <p className="meta">
                  The browser extension repeats these answers on a real application form. It never
                  derives one: a question left blank here stops the application instead of being
                  guessed.
                </p>
              </header>

              {answersStatus && (
                <p className="note">
                  {answersStatus.complete
                    ? 'Complete. Automation can use these answers.'
                    : `Still needed before automation can run: ${answersStatus.missing.join(', ')}.`}
                </p>
              )}

              <form className="settings-form" onSubmit={handleAnswersSave} noValidate>
                <div className="grid-2">
                  <label className="field">
                    <span>First name</span>
                    <input
                      type="text"
                      value={answers.firstName ?? ''}
                      maxLength={120}
                      autoComplete="given-name"
                      onChange={(event) => setAnswer('firstName', event.target.value)}
                    />
                  </label>
                  <label className="field">
                    <span>Last name</span>
                    <input
                      type="text"
                      value={answers.lastName ?? ''}
                      maxLength={120}
                      autoComplete="family-name"
                      onChange={(event) => setAnswer('lastName', event.target.value)}
                    />
                  </label>
                </div>

                <div className="grid-2">
                  <label className="field">
                    <span>Phone</span>
                    <input
                      type="tel"
                      value={answers.phone ?? ''}
                      maxLength={64}
                      autoComplete="tel"
                      onChange={(event) => setAnswer('phone', event.target.value)}
                    />
                  </label>
                  <label className="field">
                    <span>Location</span>
                    <input
                      type="text"
                      value={answers.location ?? ''}
                      maxLength={255}
                      placeholder="City, country"
                      autoComplete="address-level2"
                      onChange={(event) => setAnswer('location', event.target.value)}
                    />
                  </label>
                </div>

                <div className="grid-2">
                  <label className="field">
                    <span>LinkedIn</span>
                    <input
                      type="text"
                      value={answers.linkedinUrl ?? ''}
                      maxLength={500}
                      placeholder="linkedin.com/in/…"
                      onChange={(event) => setAnswer('linkedinUrl', event.target.value)}
                    />
                  </label>
                  <label className="field">
                    <span>GitHub</span>
                    <input
                      type="text"
                      value={answers.githubUrl ?? ''}
                      maxLength={500}
                      placeholder="github.com/…"
                      onChange={(event) => setAnswer('githubUrl', event.target.value)}
                    />
                  </label>
                </div>

                <label className="field">
                  <span>Website or portfolio</span>
                  <input
                    type="text"
                    value={answers.websiteUrl ?? ''}
                    maxLength={500}
                    placeholder="Optional"
                    onChange={(event) => setAnswer('websiteUrl', event.target.value)}
                  />
                </label>

                <div className="grid-2">
                  <label className="field">
                    <span>Authorized to work?</span>
                    <select
                      value={answers.workAuthorized ?? ''}
                      onChange={(event) => setAnswer('workAuthorized', event.target.value)}
                    >
                      <option value="">Not answered</option>
                      <option value="YES">Yes</option>
                      <option value="NO">No</option>
                      <option value="PREFER_NOT_TO_SAY">Prefer not to say</option>
                    </select>
                  </label>
                  <label className="field">
                    <span>Require sponsorship?</span>
                    <select
                      value={answers.requiresSponsorship ?? ''}
                      onChange={(event) => setAnswer('requiresSponsorship', event.target.value)}
                    >
                      <option value="">Not answered</option>
                      <option value="YES">Yes</option>
                      <option value="NO">No</option>
                      <option value="PREFER_NOT_TO_SAY">Prefer not to say</option>
                    </select>
                  </label>
                </div>

                <div className="grid-2">
                  <label className="field">
                    <span>Salary expectation</span>
                    <input
                      type="text"
                      value={answers.salaryExpectation ?? ''}
                      maxLength={120}
                      placeholder="Optional, in your own words"
                      onChange={(event) => setAnswer('salaryExpectation', event.target.value)}
                    />
                  </label>
                  <label className="field">
                    <span>Notice period</span>
                    <input
                      type="text"
                      value={answers.noticePeriod ?? ''}
                      maxLength={120}
                      placeholder="Optional, e.g. 3 months"
                      onChange={(event) => setAnswer('noticePeriod', event.target.value)}
                    />
                  </label>
                </div>

                <label className="field">
                  <span>How did you hear about us?</span>
                  <input
                    type="text"
                    value={answers.heardAboutUs ?? ''}
                    maxLength={255}
                    placeholder="Optional"
                    onChange={(event) => setAnswer('heardAboutUs', event.target.value)}
                  />
                </label>

                <div className="row">
                  <button type="submit" className="btn" disabled={savingAnswers}>
                    {savingAnswers ? 'Saving…' : 'Save answers'}
                  </button>
                  <span className="meta">Email comes from the account; change it in the Email section.</span>
                </div>
                {answersNote && <Status note={answersNote} />}
              </form>
            </section>

            <section id="password" className="settings-panel">
              <header className="settings-head">
                <h2>Password</h2>
                <p className="meta">
                  {profile.passwordLogin
                    ? 'Changing the password signs out every other session. This browser is handed a fresh token, so it stays signed in.'
                    : 'This account has no password stored against it.'}
                </p>
              </header>

              {profile.passwordLogin ? (
                <form className="settings-form" onSubmit={handlePasswordChange} noValidate>
                  <label className="field">
                    <span>Current password</span>
                    <input
                      type="password"
                      value={currentPassword}
                      autoComplete="current-password"
                      onChange={(event) => setCurrentPassword(event.target.value)}
                    />
                  </label>
                  <div className="grid-2">
                    <label className="field">
                      <span>New password</span>
                      <input
                        type="password"
                        value={newPassword}
                        autoComplete="new-password"
                        onChange={(event) => setNewPassword(event.target.value)}
                      />
                    </label>
                    <label className="field">
                      <span>Repeat new password</span>
                      <input
                        type="password"
                        value={confirmPassword}
                        autoComplete="new-password"
                        onChange={(event) => setConfirmPassword(event.target.value)}
                      />
                    </label>
                  </div>
                  <div className="row">
                    <button type="submit" className="btn" disabled={savingPassword}>
                      {savingPassword ? 'Updating…' : 'Update password'}
                    </button>
                    <span className="meta">At least 8 characters.</span>
                  </div>
                  {passwordNote && <Status note={passwordNote} />}
                </form>
              ) : (
                <p className="note">
                  You sign in with {providerLabel(profile.provider)}. Manage the password there — this
                  app never receives it.
                </p>
              )}
            </section>

            <section id="session" className="settings-panel">
              <header className="settings-head">
                <h2>Session</h2>
                <p className="meta">One browser, one token, no server-side session table.</p>
              </header>

              <dl className="kv">
                <div>
                  <dt>Status</dt>
                  <dd>Signed in in this browser</dd>
                </div>
                <div>
                  <dt>Credential</dt>
                  <dd>
                    A signed JWT kept in this browser's local storage. It carries the generation of
                    tokens this account accepts, so signing out clears it here and changing the
                    password makes it worthless everywhere at once.
                  </dd>
                </div>
              </dl>

              <div className="row">
                <button type="button" className="btn ghost" onClick={handleSignOut}>
                  Sign out
                </button>
              </div>
            </section>

            <section id="data" className="settings-panel">
              <header className="settings-head">
                <h2>Your data</h2>
                <p className="meta">
                  A portable copy of what the server holds, in one JSON file.
                </p>
              </header>

              <p className="small">
                The download includes your profile, resume versions, saved roles and their
                reports, sourcing decisions, application answers, automation history and plan.
                It does not include your password, sign-in tokens or anything belonging to
                another account.
              </p>

              <dl className="kv">
                <div>
                  <dt>Terms accepted</dt>
                  <dd>
                    {profile.termsVersion
                      ? `${profile.termsVersion} · ${formatStamp(profile.termsAcceptedAt ?? null)}`
                      : 'Not recorded — this account predates stored acceptance.'}
                  </dd>
                </div>
              </dl>

              <div className="row">
                <button type="button" className="btn ghost" onClick={handleExport} disabled={exporting}>
                  {exporting ? 'Preparing…' : 'Download my data'}
                </button>
              </div>
              {exportNote && <Status note={exportNote} />}
            </section>

            {analyticsConfigured() && (
              <section id="analytics" className="settings-panel">
                <header className="settings-head">
                  <h2>Analytics</h2>
                  <p className="meta">Off unless you allow it. Nothing is sent before you choose.</p>
                </header>

                <p className="small">
                  Anonymous usage events help show which parts of Pelagic are used. They never
                  include resume text, job descriptions or your email address. Current choice:{' '}
                  <strong>
                    {analyticsChoice === 'granted' ? 'analytics allowed' : 'analytics not allowed'}
                  </strong>
                  .
                </p>

                <div className="row">
                  <button
                    type="button"
                    className="btn ghost"
                    onClick={() => chooseAnalytics(true)}
                    disabled={analyticsChoice === 'granted'}
                  >
                    Allow analytics
                  </button>
                  <button
                    type="button"
                    className="btn ghost"
                    onClick={() => chooseAnalytics(false)}
                    disabled={analyticsChoice === 'denied'}
                  >
                    Turn analytics off
                  </button>
                </div>
              </section>
            )}

            <section id="danger" className="settings-panel danger">
              <header className="settings-head">
                <h2>Delete account</h2>
                <p className="meta">Irreversible, and immediate.</p>
              </header>

              <p className="small">
                This deletes the row for <strong>{profile.email}</strong> from the database. Scores and
                resume drafts live in this browser's session storage, so they are not touched.
              </p>

              <form className="settings-form" onSubmit={handleDelete} noValidate>
                <label className="field">
                  <span>
                    Type <code>{profile.email}</code> to confirm
                  </span>
                  <input
                    type="text"
                    value={confirmEmail}
                    autoComplete="off"
                    onChange={(event) => setConfirmEmail(event.target.value)}
                  />
                </label>

                {profile.passwordLogin && (
                  <label className="field">
                    <span>Password</span>
                    <input
                      type="password"
                      value={deletePassword}
                      autoComplete="current-password"
                      onChange={(event) => setDeletePassword(event.target.value)}
                    />
                  </label>
                )}

                <div className="row">
                  <button type="submit" className="btn danger" disabled={!emailConfirmed || deleting}>
                    {deleting ? 'Deleting…' : 'Delete my account'}
                  </button>
                  {!emailConfirmed && <span className="meta">Confirm the email first.</span>}
                </div>
                {deleteNote && <Status note={deleteNote} />}
              </form>
            </section>
          </div>
        </div>
      )}
    </div>
  )
}
