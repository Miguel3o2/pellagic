import { useEffect, useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'

export default function AuthCallback() {
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const [error, setError] = useState('')

  useEffect(() => {
    // The token arrives in the fragment, which the server never sees. It is read,
    // stored and then erased from the address bar with replaceState, so it is not
    // left in history or in a bookmark someone might save.
    const hash = new URLSearchParams(window.location.hash.replace(/^#/, ''))
    const token = hash.get('token') ?? searchParams.get('token')
    const email = hash.get('email') ?? searchParams.get('email')
    const name = hash.get('name') ?? searchParams.get('name')
    const requiresVerification = searchParams.get('requiresVerification')
    const errorParam = searchParams.get('error')

    if (errorParam) {
      setError('Social sign-in failed. Please try again or use email.')
      return
    }

    if (requiresVerification) {
      navigate(`/verify?email=${encodeURIComponent(email ?? '')}`)
      return
    }

    if (token) {
      window.history.replaceState(null, '', window.location.pathname)
      localStorage.setItem('token', token)
      localStorage.setItem('user', JSON.stringify({ email, name, emailVerified: true }))
      navigate('/evaluate')
      return
    }

    setError('No authentication data was returned.')
  }, [searchParams, navigate])

  if (error) {
    return (
      <div className="auth">
        <div className="auth-body">
          <div className="auth-card">
            <h1>Sign-in failed</h1>
            <p className="sub">{error}</p>
            <button className="btn wide" onClick={() => navigate('/login')}>
              Back to sign in
            </button>
          </div>
        </div>
      </div>
    )
  }

  return (
    <div className="auth">
      <div className="auth-body">
        <div className="auth-card">
          <h1>Signing you in…</h1>
          <p className="sub">Finishing authentication. This should only take a moment.</p>
        </div>
      </div>
    </div>
  )
}
