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
 */

const KEY = (import.meta.env.VITE_POSTHOG_KEY ?? '').trim()
const HOST = (import.meta.env.VITE_POSTHOG_HOST ?? 'https://us.i.posthog.com').replace(/\/+$/, '')
const STORAGE_KEY = 'pelagic_analytics_id'

const ENABLED = KEY.length > 0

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

export function analyticsEnabled(): boolean {
  return ENABLED
}

/** Called once at boot. It is safe to call when no key is configured. */
export function initAnalytics(): void {
  if (!ENABLED || typeof window === 'undefined') return
  // Touch the id so the first event and the pageview share one browser id.
  id()
}

export function track(event: string, properties: Record<string, unknown> = {}): void {
  if (!ENABLED || typeof window === 'undefined') return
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
  if (!ENABLED) return
  track('$identify', { $set: properties })
}

export function trackPageview(path: string): void {
  if (!ENABLED) return
  track('$pageview', { path })
}

/** Start a fresh anonymous id, for example after signing out on a shared device. */
export function resetAnalytics(): void {
  if (typeof window === 'undefined') {
    distinctId = newId()
    return
  }
  try {
    window.localStorage.removeItem(STORAGE_KEY)
  } catch {
    // ignore storage failures
  }
  distinctId = newId()
}
