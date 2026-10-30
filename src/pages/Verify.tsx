import { useEffect, useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import AuthBrand from '../components/AuthBrand'
import { getConfig, resendVerification, verifyCode } from '../lib/api'
import { writeToken } from '../lib/session'
import { identify, track } from '../lib/analytics'

export default function Verify() {
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const [code, setCode] = useState('')
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [codeDelivery, setCodeDelivery] = useState<'email' | 'console'>('email')

  const email = searchParams.get('email') || ''

  useEffect(() => {
    getConfig().then((config) => setCodeDelivery(config.codeDelivery))
  }, [])

  const handleVerify = async (e: React.FormEvent) => {
    e.preventDefault()
    setLoading(true)
    setError('')

    try {
      const data = await verifyCode({ email, code })

      writeToken(data.token ?? '')
      localStorage.setItem(
        'user',
        JSON.stringify({
          email: data.email,
          name: data.name,
          emailVerified: true,
        })
      )

      identify({ email_verified: true, signup_method: 'email' })
      track('signup_completed', { method: 'email' })
      navigate('/evaluate')
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Verification failed')
    } finally {
      setLoading(false)
    }
  }

  const handleResendCode = async () => {
    setLoading(true)
    setError('')
    setNotice('')

    try {
      await resendVerification(email)
      setNotice(
        codeDelivery === 'email'
          ? 'A fresh code is on its way to your inbox.'
          : 'A fresh code has been printed to the backend console.'
      )
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not resend the code')
    } finally {
      setLoading(false)
    }
  }

  return (
    <div className="auth">
      <aside className="auth-art">
        <img className="bg" src="/images/cfe1591b1db68bfda905998882f79894.jpg" alt="" />
        <span className="brand-name">Pelagic</span>
        <div>
          <h2>Confirm the address, then we score.</h2>
          <p className="meta" style={{ marginTop: '1rem' }}>
            Six digits · ten minutes to use them
          </p>
        </div>
      </aside>

      <div className="auth-body">
        <AuthBrand />
        <div className="auth-card">
          <h1>Verify your email</h1>
          <p className="sub">
            We sent a six-digit code to <strong>{email}</strong>
          </p>

          <form className="auth-stack" onSubmit={handleVerify}>
            <input
              className="code-input"
              aria-label="Verification code"
              type="text"
              value={code}
              onChange={(e) => setCode(e.target.value)}
              placeholder="······"
              inputMode="numeric"
              maxLength={6}
              required
            />

            {error && <div className="alert">{error}</div>}
            {notice && <div className="status ok">{notice}</div>}

            <button type="submit" className="btn wide" disabled={loading || code.length !== 6}>
              {loading ? 'Verifying…' : 'Verify email'}
            </button>

            <button type="button" className="btn ghost wide" onClick={handleResendCode} disabled={loading}>
              Resend code
            </button>
          </form>

          {codeDelivery === 'console' && (
            <div className="hint">
              <strong>Local mode:</strong> email is not configured, so the six-digit code is printed to the
              backend console.
            </div>
          )}
        </div>
      </div>
    </div>
  )
}
