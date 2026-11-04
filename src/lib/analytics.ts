/**
 * Small PostHog Cloud client.
 *
 * We use the capture HTTP endpoint rather than the full SDK because the
 * activation funnel needs a handful of named events, not session replay or
 * feature flags. Keeping it dependency-free also keeps the bundle and the
 * privacy surface small.
 *
 * Nothing here sends resume text, job descriptions or email addresses. The
 * distinct id is a random browser id, not an account identifier, and events
 * carry only the product facts the funnel needs.
 *
 * Analytics is off until the visitor says otherwise. A configured key only
 * makes the consent prompt possible; it does not authorise a request. The
 * choice lives in localStorage under its own key, separate from the anonymous
 * id, so declining leaves no analytics identifier behind.
 */

const KEY = (import.meta.env.VITE_POSTHOG_KEY ?? '').trim()
const HOST = (import.meta.env.VITE_POSTHOG_HOST ?? 'https://us.i.posthog.com').replace(/\/+$/, '')
const STORAGE_KEY = 'pelagic_analytics_id'
const CONSENT_KEY = 'pelagic_analytics_consent'

const ENABLED = KEY.length > 0

export type AnalyticsConsent = 'granted' | 'denied'

let distinctId: string | null = null

function newId(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID()
  }
  return `anon-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 12)}`
}

function id(): string {
  if (distinctId) return distinctId
  if (typeof window === 'undefined') {
    distinctId = newId()
    return distinctId
  }
  try {
    distinctId = window.localStorage.getItem(STORAGE_KEY) || newId()
    window.localStorage.setItem(STORAGE_KEY, distinctId)
  } catch {
    distinctId = newId()
  }
  return distinctId
}

function clearId(): void {
  distinctId = null
  if (typeof window === 'undefined') return
  try {
    window.localStorage.removeItem(STORAGE_KEY)
  } catch {
    // ignore storage failures
  }
}

/** True when a PostHog key was compiled into this build. */
export function analyticsConfigured(): boolean {
  return ENABLED
}

/** The stored decision, or null when the visitor has not been asked yet. */
export function analyticsConsent(): AnalyticsConsent | null {
  if (typeof window === 'undefined') return null
  try {
    const value = window.localStorage.getItem(CONSENT_KEY)
    return value === 'granted' || value === 'denied' ? value : null
  } catch {
    return null
  }
}

/** Every send path goes through this: configured *and* explicitly allowed. */
function allowed(): boolean {
  return ENABLED && analyticsConsent() === 'granted'
}

/**
 * Records the visitor's choice. Declining also forgets the anonymous id, so a
 * later opt-in starts a fresh one rather than reviving a profile that was
 * created before consent existed.
 */
export function setAnalyticsConsent(granted: boolean): void {
  if (typeof window === 'undefined') return
  try {
    window.localStorage.setItem(CONSENT_KEY, granted ? 'granted' : 'denied')
  } catch {
    // ignore storage failures
  }
  if (granted) {
    initAnalytics()
  } else {
    clearId()
  }
}

/** Called once at boot. It is safe to call when no key is configured. */
export function initAnalytics(): void {
  if (!allowed() || typeof window === 'undefined') return
  // Touch the id so the first event and the pageview share one browser id.
  id()
}

export function track(event: string, properties: Record<string, unknown> = {}): void {
  if (!allowed() || typeof window === 'undefined') return
  const payload = {
    api_key: KEY,
    event,
    distinct_id: id(),
    properties: {
      ...properties,
      $lib: 'pelagic-web',
      $current_url: window.location.href,
    },
    timestamp: new Date().toISOString(),
  }

  // Analytics must never break the product. A blocked request, an ad blocker
  // or a transient outage is silent by design.
  void fetch(`${HOST}/capture/`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
    keepalive: true,
  }).catch(() => undefined)
}

/** Attach non-identifying account facts to the anonymous browser id. */
export function identify(properties: Record<string, unknown>): void {
  if (!allowed()) return
  track('$identify', { $set: properties })
}

export function trackPageview(path: string): void {
  if (!allowed()) return
  track('$pageview', { path })
}

/** Start a fresh anonymous id, for example after signing out on a shared device. */
export function resetAnalytics(): void {
  clearId()
  distinctId = newId()
}
