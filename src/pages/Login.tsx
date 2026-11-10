import { useEffect, useState, type ReactNode } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import AuthBrand from '../components/AuthBrand'
import {
  API_BASE_URL,
  forgotPassword,
  getConfig,
  login,
  registerUser,
  type AppConfig,
} from '../lib/api'
import { writeToken } from '../lib/session'
import { track } from '../lib/analytics'

type Mode = 'signin' | 'signup' | 'forgot'

const PROVIDER_LABELS: Record<string, string> = {
  google: 'Google',
  github: 'GitHub',
}

const PROVIDER_ICONS: Record<string, ReactNode> = {
  google: (
    <svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
      <path d="M22.56 12.25c0-.78-.07-1.53-.2-2.25H12v4.26h5.92c-.26 1.37-1.04 2.53-2.21 3.31v2.77h3.57c2.08-1.92 3.28-4.74 3.28-8.09z" />
      <path d="M12 23c2.97 0 5.46-.98 7.28-2.66l-3.57-2.77c-.98.66-2.23 1.06-3.71 1.06-2.86 0-5.29-1.93-6.16-4.53H2.18v2.84C3.99 20.53 7.7 23 12 23z" />
      <path d="M5.84 14.09c-.22-.66-.35-1.36-.35-2.09s.13-1.43.35-2.09V7.07H2.18C1.43 8.55 1 10.22 1 12s.43 3.45 1.18 4.93l2.85-2.22.81-.62z" />
      <path d="M12 5.38c1.62 0 3.06.56 4.21 1.64l3.15-3.15C17.45 2.09 14.97 1 12 1 7.7 1 3.99 3.47 2.18 7.07l3.66 2.84c.87-2.6 3.3-4.53 6.16-4.53z" />
    </svg>
  ),
  github: (
    <svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
      <path d="M12 0c-6.626 0-12 5.373-12 12 0 5.302 3.438 9.8 8.207 11.387.599.111.793-.261.793-.577v-2.234c-3.338.726-4.033-1.416-4.033-1.416-.546-1.387-1.333-1.756-1.333-1.756-1.089-.745.083-.729.083-.729 1.205.084 1.839 1.237 1.839 1.237 1.07 1.834 2.807 1.304 3.492.997.107-.775.418-1.305.762-1.604-2.665-.305-5.467-1.334-5.467-5.931 0-1.311.469-2.381 1.236-3.221-.124-.303-.535-1.524.117-3.176 0 0 1.008-.322 3.301 1.23.957-.266 1.983-.399 3.003-.404 1.02.005 2.047.138 3.006.404 2.291-1.552 3.297-1.23 3.297-1.23.653 1.653.242 2.874.118 3.176.77.84 1.235 1.911 1.235 3.221 0 4.609-2.807 5.624-5.479 5.921.43.372.823 1.102.823 2.222v3.293c0 .319.192.694.801.576 4.765-1.589 8.199-6.086 8.199-11.386 0-6.627-5.373-12-12-12z" />
    </svg>
  ),
}

/** "Gmail" rather than "gmail.com", matching how the backend phrases it. */
function signupDomainLabel(domains: string[]): string {
  const names = new Set(
    domains.map((domain) => {
      if (domain === 'gmail.com' || domain === 'googlemail.com') return 'Gmail'
      if (domain === 'outlook.com' || domain === 'hotmail.com' || domain === 'live.com')
        return 'Outlook'
      if (domain === 'yahoo.com') return 'Yahoo'
      if (domain === 'icloud.com' || domain === 'me.com') return 'iCloud'
      if (domain === 'proton.me' || domain === 'protonmail.com') return 'Proton'
      return domain
    })
  )
  return [...names].join(' or ')
}

/**
 * Mirrors the backend's allow-list so a wrong address is caught before the round
 * trip. The backend remains the authority; this only saves a wasted submit.
 */
function domainIsAllowed(email: string, allowedDomains: string[]): boolean {
  if (allowedDomains.length === 0) return true
  const domain = email.trim().toLowerCase().split('@').pop() ?? ''
  return allowedDomains.includes(domain)
}

function storeSession(data: { token?: string; email?: string; name?: string; emailVerified?: boolean }) {
  writeToken(data.token ?? '')
  localStorage.setItem(
    'user',
    JSON.stringify({
      email: data.email,
      name: data.name,
      emailVerified: data.emailVerified ?? true,
    })
  )
}

export default function Login() {
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const requestedNext = searchParams.get('next')
  const nextPath =
    requestedNext && requestedNext.startsWith('/') && !requestedNext.startsWith('//')
      ? requestedNext
      : '/evaluate'
  const [mode, setMode] = useState<Mode>('signin')
  const [name, setName] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [acceptedTerms, setAcceptedTerms] = useState(false)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const [config, setConfig] = useState<AppConfig>({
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
  })

  useEffect(() => {
    getConfig().then(setConfig)
  }, [])

  useEffect(() => {
    if (searchParams.get('error')) {
      setError('Social sign-in failed. Try again, or use email and password.')
    }
  }, [searchParams])

  const social = (provider: string) => {
    track('social_signin_started', { provider })
    setLoading(true)
    window.location.href = `${API_BASE_URL}/oauth2/authorization/${provider}`
  }

  const submit = async (e: React.FormEvent) => {
    e.preventDefault()
    setError('')

    if (mode === 'signup' && !domainIsAllowed(email, config.signupDomains)) {
      setError(
        `Sign-up is limited to ${signupDomainLabel(config.signupDomains)} addresses at the moment.`
      )
      return
    }

    if (mode === 'signup' && !acceptedTerms) {
      setError('Accept the Terms and Privacy Policy to create an account.')
      return
    }

    setLoading(true)
    track(mode === 'signup' ? 'signup_started' : mode === 'signin' ? 'signin_started' : 'password_reset_started')

    try {
      if (mode === 'forgot') {
        await forgotPassword(email)
        track('password_reset_requested')
        navigate(`/reset?email=${encodeURIComponent(email.trim())}`)
        return
      }

      const data =
        mode === 'signin'
          ? await login({ email, password })
          : await registerUser({
              name,
              email,
              password,
              acceptedTerms: true,
              termsVersion: config.terms.version,
            })

      if (data.requiresVerification) {
        track('signup_verification_sent')
        navigate(`/verify?email=${encodeURIComponent(data.email ?? email)}`)
      } else if (data.token) {
        storeSession(data)
        track(mode === 'signup' ? 'signup_completed' : 'signin_completed')
        navigate(nextPath)
      } else {
        setError('The server returned an unexpected response.')
        setLoading(false)
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Something went wrong')
      setLoading(false)
    }
  }

  return (
    <div className="auth">
      <aside className="auth-art">
        <img className="bg" src="/images/cfe1591b1db68bfda905998882f79894.jpg" alt="" />
        <span className="brand-name">Pelagic</span>
        <div>
          <h2>Five axes, quoted evidence, no invented experience.</h2>
          <p className="meta" style={{ marginTop: '1rem' }}>
            Resume × posting · scoring you can argue with
          </p>
        </div>
      </aside>

      <div className="auth-body">
        <AuthBrand />
        <div className="auth-card">
          <h1>
            {mode === 'signin' ? 'Sign in' : mode === 'signup' ? 'Create your account' : 'Reset your password'}
          </h1>
          <p className="sub">
            {mode === 'signin'
              ? 'Open the evaluation workspace.'
              : mode === 'signup'
                ? 'One account, unlimited evaluations on the demo.'
                : 'Enter the address on the account and a six-digit code will be sent to it.'}
          </p>

          <form className="auth-stack" onSubmit={submit}>
            {mode === 'signup' && (
              <label className="field">
                <span>Name</span>
                <input
                  aria-label="Name"
                  value={name}
                  onChange={(e) => setName(e.target.value)}
                  autoComplete="name"
                  required
                />
              </label>
            )}

            <label className="field">
              <span>Email</span>
              <input
                aria-label="Email"
                type="email"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                autoComplete="email"
                required
              />
              {mode === 'signup' && config.signupDomains.length > 0 && (
                <small className="field-hint">
                  Use your {signupDomainLabel(config.signupDomains)} address — the verification
                  code is sent there.
                </small>
              )}
            </label>

            {mode === 'signup' && (
              <label className="terms-check">
                <input
                  type="checkbox"
                  checked={acceptedTerms}
                  onChange={(event) => setAcceptedTerms(event.target.checked)}
                  required
                />
                <span>
                  I agree to the <Link to="/terms">Terms of Service</Link> and the{' '}
                  <Link to="/privacy">Privacy Policy</Link>.
                </span>
              </label>
            )}

            {mode !== 'forgot' && (
              <label className="field">
                <span>Password</span>
                <input
                  aria-label="Password"
                  type="password"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  autoComplete={mode === 'signin' ? 'current-password' : 'new-password'}
                  // Matches what the server accepts, so a password it would refuse
                  // is refused here first, with the browser's own explanation,
                  // instead of surviving a round trip to a validation error.
                  minLength={mode === 'signup' ? 8 : undefined}
                  maxLength={72}
                  required
                />
              </label>
            )}

            {mode === 'signin' && (
              <p className="auth-alt">
                <button
                  type="button"
                  className="link-btn"
                  onClick={() => {
                    setMode('forgot')
                    setError('')
                  }}
                >
                  Forgot your password?
                </button>
              </p>
            )}

            {error && <div className="alert">{error}</div>}

            <button type="submit" className="btn wide" disabled={loading}>
              {loading
                ? 'Please wait…'
                : mode === 'signin'
                  ? 'Sign in'
                  : mode === 'signup'
                    ? 'Create account'
                    : 'Email me a reset code'}
            </button>
          </form>

          <p className="auth-alt">
            {mode === 'forgot' ? (
              <>
                Remembered it?{' '}
                <button
                  type="button"
                  className="link-btn"
                  onClick={() => {
                    setMode('signin')
                    setError('')
                  }}
                >
                  Sign in
                </button>
              </>
            ) : (
              <>
                {mode === 'signin' ? "Don't have an account?" : 'Already have an account?'}{' '}
                <button
                  type="button"
                  className="link-btn"
                  onClick={() => {
                    setMode(mode === 'signin' ? 'signup' : 'signin')
                    setError('')
                  }}
                >
                  {mode === 'signin' ? 'Create one' : 'Sign in'}
                </button>
              </>
            )}
          </p>

          {config.providers.length > 0 && mode !== 'forgot' && (
            <>
              <div className="divider">
                <span>or continue with</span>
              </div>

              <p className="terms-social">
                By continuing with a provider you agree to the <Link to="/terms">Terms of Service</Link>{' '}
                and the <Link to="/privacy">Privacy Policy</Link>.
              </p>

              <div className="auth-stack">
                {config.providers.map((provider) => (
                  <button
                    key={provider}
                    type="button"
                    className={`btn ${provider}`}
                    onClick={() => social(provider)}
                    disabled={loading}
                  >
                    {PROVIDER_ICONS[provider]}
                    {PROVIDER_LABELS[provider] ?? provider}
                  </button>
                ))}
              </div>
            </>
          )}
        </div>
      </div>
    </div>
  )
}
