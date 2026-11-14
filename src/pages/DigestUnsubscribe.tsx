import { useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { unsubscribeFromDigest } from '../lib/api'

/**
 * The page an unsubscribe link in a digest leads to.
 *
 * <p>The email links here rather than straight to the API because a mail
 * scanner that prefetches links must not be able to turn someone's email off.
 * The button is the confirmation: the POST only happens on a click. All it
 * changes is that one saved search's email switch; the search itself stays.
 */
export default function DigestUnsubscribe() {
  const [searchParams] = useSearchParams()
  const token = searchParams.get('token') ?? ''
  const [state, setState] = useState<'idle' | 'busy' | 'done' | 'error'>('idle')
  const [error, setError] = useState('')

  async function turnOff() {
    setState('busy')
    setError('')
    try {
      await unsubscribeFromDigest(token)
      setState('done')
    } catch (caught) {
      setError(caught instanceof Error ? caught.message : 'Could not turn off that email')
      setState('error')
    }
  }

  return (
    <div className="page">
      <div className="page-head">
        <p className="eyebrow">Saved-search email</p>
        <h1>{state === 'done' ? 'That email is off.' : 'Turn off this saved-search email?'}</h1>
        <p className="lede">
          {state === 'done'
            ? 'Pelagic will not send new-role emails for that saved search. The search itself is still in your account, and you can turn the email back on from the job search page.'
            : 'This turns off the new-role email for one saved search. The search and its filters stay in your account, and the feed keeps working.'}
        </p>
      </div>

      {!token && (
        <p className="status error" role="status">
          <span>
            This link has no unsubscribe token. Open the job search page and turn the email off there.
          </span>
        </p>
      )}

      {state === 'error' && (
        <p className="status error" role="status">
          <span>{error}</span>
        </p>
      )}

      <div className="row">
        {state !== 'done' && (
          <button
            type="button"
            className="btn"
            disabled={!token || state === 'busy'}
            onClick={() => void turnOff()}
          >
            {state === 'busy' ? 'Turning it off...' : 'Turn off this email'}
          </button>
        )}
        <Link className="btn ghost" to="/jobs">
          {state === 'done' ? 'Go to the job search' : 'Keep the email and go to the job search'}
        </Link>
      </div>

      <p className="meta" style={{ marginTop: '1.25rem' }}>
        An unsubscribe link only works for the saved search it names. If you are signed in, you can
        also manage every saved search from the job search page.
      </p>
    </div>
  )
}
