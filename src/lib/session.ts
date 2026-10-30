/**
 * Minimal session helpers. The JWT lives under `token`; the display name under
 * `user`. A tiny custom event lets the nav re-read it in place when the account
 * page renames the user, without a full reload.
 */
import { resetAnalytics } from './analytics'

export const SESSION_EVENT = 'pelagic:user'

export interface SessionUser {
  name?: string
  email?: string
  emailVerified?: boolean
}

export function readUser(): SessionUser | null {
  try {
    return JSON.parse(localStorage.getItem('user') || 'null')
  } catch {
    return null
  }
}

export function writeUser(user: SessionUser | null) {
  if (user) {
    localStorage.setItem('user', JSON.stringify(user))
  } else {
    localStorage.removeItem('user')
  }
  window.dispatchEvent(new Event(SESSION_EVENT))
}

/**
 * Stores a token. Worth a function because it is written from four places — sign
 * in, sign up, password reset, and a password change — and a password change is
 * the one that matters: it retires the token the browser was holding, so the
 * replacement has to be kept or the next request signs the person out.
 */
export function writeToken(token: string) {
  localStorage.setItem('token', token)
}

export function clearSession() {
  localStorage.removeItem('token')
  writeUser(null)
  // Start a fresh anonymous analytics id after sign-out, so a shared browser
  // does not merge two people's activation funnels.
  resetAnalytics()
}
