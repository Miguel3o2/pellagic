import { useState } from 'react'
import {
  analyticsConfigured,
  analyticsConsent,
  setAnalyticsConsent,
  trackPageview,
  type AnalyticsConsent as Choice,
} from '../lib/analytics'

/**
 * A first-visit analytics prompt, shown only when a PostHog key is compiled in
 * and the visitor has not decided yet. Nothing is sent before a choice.
 */
export default function AnalyticsConsent() {
  const [choice, setChoice] = useState<Choice | null>(() => analyticsConsent())

  if (!analyticsConfigured() || choice !== null) {
    return null
  }

  function choose(granted: boolean) {
    setAnalyticsConsent(granted)
    setChoice(granted ? 'granted' : 'denied')
    if (granted) {
      // The pageview for this route already happened before the choice existed.
      trackPageview(window.location.pathname + window.location.search)
    }
  }

  return (
    <div className="consent-banner" role="dialog" aria-label="Analytics choice">
      <p>
        <strong>Anonymous usage analytics?</strong> It helps show which parts of Pelagic are
        used. It never includes resume text, job descriptions or your email address. You can
        change this later on the account page.
      </p>
      <div className="row">
        <button type="button" className="btn sm" onClick={() => choose(true)}>
          Allow analytics
        </button>
        <button type="button" className="btn ghost sm" onClick={() => choose(false)}>
          No thanks
        </button>
      </div>
    </div>
  )
}
