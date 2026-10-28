import { useEffect, useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import AuthBrand from '../components/AuthBrand'
import { forgotPassword, getConfig, resetPassword } from '../lib/api'
import { writeToken } from '../lib/session'

/**
 * Choosing a new password, once the code from the inbox has arrived.
 *
 * <p>Two things are worth knowing here rather than discovering later. The code is
 * spent by this page, so a wrong new password costs a trip back to the inbox
 * rather than a second attempt — hence the check that the two boxes agree before
 * anything is sent. And completing the reset signs the person in on the spot: the
 * backend hands back a token signed for the account's new generation, which is the
 * same act that retires every session that was open before it.
 */
export default function Reset() {
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const [code, setCode] = useState('')
  const [password, setPassword] = useState('')
  const [confirm, setConfirm] = useState('')
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [codeDelivery, setCodeDelivery] = useState<'email' | 'console'>('email')

  const email = searchParams.get('email') || ''

  useEffect(() => {
    getConfig().then((config) => setCodeDelivery(config.codeDelivery))
  }, [])

  const handleReset = async (e: React.FormEvent) => {
    e.preventDefault()
    setError('')
    setNotice('')

    if (password.length < 8) {
      setError('The new password needs at least 8 characters.')
      return
    }

    if (password !== confirm) {
      setError('The two passwords do not match.')
      return
    }

    setLoading(true)

    try {
      const data = await resetPassword({ email, code, newPassword: password })

      writeToken(data.token ?? '')
      localStorage.setItem(
        'user',
        JSON.stringify({
          email: data.email,
          name: data.name,
          emailVerified: true,
        })
      )

      navigate('/evaluate')
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not reset the password')
      setLoading(false)
    }
  }

  const handleResendCode = async () => {
    setLoading(true)
    setError('')
    setNotice('')

    try {
      await forgotPassword(email)
      setNotice(
        codeDelivery === 'email'
          ? 'A fresh code is on its way to your inbox.'
          : 'A fresh code has been printed to the backend console.'
      )
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not send another code')
    } finally {
      setLoading(false)
    }
  }

  if (!email) {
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
            <h1>Reset your password</h1>
            <p className="sub">
              This page needs the address the code was sent to. Start from the sign-in page.
            </p>
            <p className="auth-alt">
              <Link className="link-btn" to="/login">
                Back to sign in
              </Link>
            </p>
          </div>
        </div>
      </div>
    )
  }

  return (
    <div className="auth">
      <aside className="auth-art">
        <img className="bg" src="/images/cfe1591b1db68bfda905998882f79894.jpg" alt="" />
        <span className="brand-name">Pelagic</span>
        <div>
          <h2>Choose a new password. Every other session ends.</h2>
          <p className="meta" style={{ marginTop: '1rem' }}>
            Six digits · ten minutes to use them
          </p>
        </div>
      </aside>

      <div className="auth-body">
        <AuthBrand />
        <div className="auth-card">
          <h1>Choose a new password</h1>
          <p className="sub">
            We sent a six-digit code to <strong>{email}</strong>
          </p>

          <form className="auth-stack" onSubmit={handleReset}>
            <input
              className="code-input"
              aria-label="Reset code"
              type="text"
              value={code}
              onChange={(e) => setCode(e.target.value)}
              placeholder="······"
              inputMode="numeric"
              maxLength={6}
              required
            />

            <label className="field">
              <span>New password</span>
              <input
                aria-label="New password"
                type="password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                autoComplete="new-password"
                minLength={8}
                maxLength={72}
                required
              />
            </label>

            <label className="field">
              <span>Repeat new password</span>
              <input
                aria-label="Repeat new password"
                type="password"
                value={confirm}
                onChange={(e) => setConfirm(e.target.value)}
                autoComplete="new-password"
                minLength={8}
                maxLength={72}
                required
              />
            </label>

            {error && <div className="alert">{error}</div>}
            {notice && <div className="status ok">{notice}</div>}

            <button
              type="submit"
              className="btn wide"
              disabled={loading || code.length !== 6 || password.length < 8 || confirm.length < 8}
            >
              {loading ? 'Setting your password…' : 'Set new password and sign in'}
            </button>

            <button
              type="button"
              className="btn ghost wide"
              onClick={handleResendCode}
              disabled={loading}
            >
              Send a new code
            </button>
          </form>

          <div className="hint">
            <strong>Heads up:</strong> setting the password signs out every device that is signed in,
            including this browser if you were already signed in elsewhere. That is the point — it is
            what makes the change count.
          </div>

          {codeDelivery === 'console' && (
            <div className="hint">
              <strong>Local mode:</strong> email is not configured, so the six-digit code is printed
              to the backend console.
            </div>
          )}

          <p className="auth-alt">
            <Link className="link-btn" to="/login">
              Back to sign in
            </Link>
          </p>
        </div>
      </div>
    </div>
  )
}
