import { useEffect, useRef, useState } from 'react'
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom'
import { readUser, clearSession, SESSION_EVENT, type SessionUser } from '../lib/session'

const LOGO = '/images/cfe1591b1db68bfda905998882f79894.jpg'

export default function Layout() {
  const navigate = useNavigate()
  const location = useLocation()
  const [user, setUser] = useState<SessionUser | null>(() => readUser())
  const [menuOpen, setMenuOpen] = useState(false)
  const [learnOpen, setLearnOpen] = useState(false)
  const learnRef = useRef<HTMLDivElement>(null)
  const learnActive = ['/method', '/anatomy', '/field-guide'].includes(location.pathname)

  // The account page can rename the user; keep the header honest without a reload.
  useEffect(() => {
    const sync = () => setUser(readUser())
    window.addEventListener(SESSION_EVENT, sync)
    window.addEventListener('storage', sync)
    return () => {
      window.removeEventListener(SESSION_EVENT, sync)
      window.removeEventListener('storage', sync)
    }
  }, [])

  // A route change is the end of a mobile menu's useful life.
  useEffect(() => {
    setMenuOpen(false)
    setLearnOpen(false)
  }, [location.pathname])

  // The Learn menu is a popover on wide screens and an inline group on small
  // ones. Close it when the pointer goes elsewhere, or when Escape is pressed.
  useEffect(() => {
    if (!learnOpen) return
    const onPointerDown = (event: MouseEvent) => {
      if (learnRef.current && !learnRef.current.contains(event.target as Node)) {
        setLearnOpen(false)
      }
    }
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setLearnOpen(false)
    }
    document.addEventListener('mousedown', onPointerDown)
    document.addEventListener('keydown', onKeyDown)
    return () => {
      document.removeEventListener('mousedown', onPointerDown)
      document.removeEventListener('keydown', onKeyDown)
    }
  }, [learnOpen])

  const handleLogout = () => {
    clearSession()
    setMenuOpen(false)
    navigate('/')
  }

  return (
    <div className="shell">
      <header className={`nav${menuOpen ? ' is-open' : ''}`}>
        <NavLink to="/" className="brand" aria-label="Pelagic home">
          <img className="brand-logo" src={LOGO} alt="" />
          <span className="brand-name">Pelagic</span>
        </NavLink>

        <button
          type="button"
          className="nav-toggle"
          aria-expanded={menuOpen}
          aria-controls="primary-nav"
          onClick={() => setMenuOpen((open) => !open)}
        >
          <span className="visually-hidden">{menuOpen ? 'Close menu' : 'Open menu'}</span>
          <svg viewBox="0 0 24 24" width="20" height="20" aria-hidden="true">
            {menuOpen ? (
              <path d="M5 5l14 14M19 5L5 19" fill="none" stroke="currentColor" strokeWidth="1.8" />
            ) : (
              <path d="M4 7h16M4 12h16M4 17h16" fill="none" stroke="currentColor" strokeWidth="1.8" />
            )}
          </svg>
        </button>

        <nav id="primary-nav" className="nav-links" aria-label="Primary">
          <NavLink to="/evaluate">Evaluate</NavLink>
          <NavLink to="/sourcing">Sourcing</NavLink>
          <NavLink to="/tracker">Tracker</NavLink>
          <NavLink to="/jobs">Role library</NavLink>
          <div className={`nav-menu${learnOpen ? ' is-open' : ''}`} ref={learnRef}>
            <button
              type="button"
              className={`nav-menu-toggle${learnActive ? ' active' : ''}`}
              aria-expanded={learnOpen}
              aria-haspopup="menu"
              onClick={() => setLearnOpen((open) => !open)}
            >
              Learn
              <svg viewBox="0 0 12 12" width="11" height="11" aria-hidden="true">
                <path d="M2 4l4 4 4-4" fill="none" stroke="currentColor" strokeWidth="1.6" />
              </svg>
            </button>
            {learnOpen && (
              <div className="nav-menu-panel" role="menu">
                <NavLink to="/method" role="menuitem">
                  <span>Method</span>
                  <small>The axes, weights and arithmetic</small>
                </NavLink>
                <NavLink to="/anatomy" role="menuitem">
                  <span>Score anatomy</span>
                  <small>Open a real report, piece by piece</small>
                </NavLink>
                <NavLink to="/field-guide" role="menuitem">
                  <span>Field guide</span>
                  <small>How to read a score before you apply</small>
                </NavLink>
              </div>
            )}
          </div>
          <NavLink to="/pricing">Pricing</NavLink>
          <NavLink to="/about">About</NavLink>
          {user && <NavLink to="/dashboard/automation">Dashboard</NavLink>}
          {user ? (
            <>
              <NavLink to="/account" className="nav-user">
                {user.name || user.email}
              </NavLink>
              <button onClick={handleLogout} className="btn ghost sm">
                Sign out
              </button>
            </>
          ) : (
            <Link to="/login" className="btn sm">
              Sign in
            </Link>
          )}
        </nav>
      </header>

      <main>
        <Outlet />
      </main>

      <footer className="footer">
        <div className="footer-grid">
          <div>
            <div className="footer-brand">
              <img className="brand-logo" src={LOGO} alt="" />
              <span className="brand-name">Pelagic</span>
            </div>
            <p className="footer-tag">
              Scores a resume against a specific posting — axis by axis, with the evidence quoted back to
              you. It reports missing skills; it never invents them.
            </p>
          </div>

          <div>
            <h4>Product</h4>
            <ul>
              <li>
                <Link to="/evaluate">Evaluate a role</Link>
              </li>
              <li>
                <Link to="/sourcing">Source roles</Link>
              </li>
              <li>
                <Link to="/tracker">Your tracker</Link>
              </li>
              <li>
                <Link to="/jobs">Role library</Link>
              </li>
              <li>
                <Link to="/pricing">Pricing</Link>
              </li>
              <li>
                <Link to="/about">About Pelagic</Link>
              </li>
            </ul>
          </div>

          <div>
            <h4>Method</h4>
            <ul>
              <li>
                <Link to="/method">How a score is made</Link>
              </li>
              <li>
                <Link to="/anatomy">Anatomy of a score</Link>
              </li>
              <li>
                <Link to="/field-guide">Field guide</Link>
              </li>
              <li>
                <a href="/method#scoring">Axes &amp; weights</a>
              </li>
              <li>
                <a href="/method#guardrails">What we will not do</a>
              </li>
            </ul>
          </div>

          <div>
            <h4>Account</h4>
            <ul>
              {user ? (
                <>
                  <li>
                    <Link to="/dashboard/automation">Control room</Link>
                  </li>
                  <li>
                    <Link to="/dashboard/subscription">Plan &amp; quota</Link>
                  </li>
                  <li>
                    <Link to="/account">Your account</Link>
                  </li>
                </>
              ) : (
                <li>
                  <Link to="/login">Sign in</Link>
                </li>
              )}
              <li>
                <Link to="/evaluate">Workspace</Link>
              </li>
              <li>
                <Link to="/method#limits">Limits</Link>
              </li>
            </ul>
          </div>
        </div>

        <div className="footer-base">
          <span>© {new Date().getFullYear()} Pelagic</span>
          <nav className="footer-legal" aria-label="Legal">
            <Link to="/privacy">Privacy</Link>
            <Link to="/terms">Terms</Link>
            <Link to="/dpa">DPA</Link>
            <span>Deterministic scoring · no invented experience</span>
          </nav>
        </div>
      </footer>
    </div>
  )
}
