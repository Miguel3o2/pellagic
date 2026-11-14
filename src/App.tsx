import { lazy, Suspense, useEffect } from 'react'
import { Route, Routes, Navigate, useLocation } from 'react-router-dom'
import Analytics from './components/Analytics'
import AnalyticsConsent from './components/AnalyticsConsent'
import RouteMeta from './components/RouteMeta'
import Layout from './components/Layout'
import Home from './pages/Home'

// Every page used to be a static import, so a first visit downloaded the whole
// product - the 44 kB account page and the 42 kB automation dashboard included -
// before it could paint the home page. Each route now has its own chunk. Home
// and the layout stay eager because they are the first paint; everything else
// is fetched when the visitor actually opens it.
const Evaluate = lazy(() => import('./pages/Evaluate'))
const Report = lazy(() => import('./pages/Report'))
const Jobs = lazy(() => import('./pages/Jobs'))
const ImportJobs = lazy(() => import('./pages/ImportJobs'))
const RoleLibrary = lazy(() => import('./pages/RoleLibrary'))
const Tracker = lazy(() => import('./pages/Tracker'))
const Method = lazy(() => import('./pages/Method'))
const Anatomy = lazy(() => import('./pages/Anatomy'))
const FieldGuide = lazy(() => import('./pages/FieldGuide'))
const About = lazy(() => import('./pages/About'))
const Pricing = lazy(() => import('./pages/Pricing'))
const Privacy = lazy(() => import('./pages/Privacy'))
const Terms = lazy(() => import('./pages/Terms'))
const DPA = lazy(() => import('./pages/DPA'))
const Billing = lazy(() => import('./pages/Billing'))
const DashboardAutomation = lazy(() => import('./pages/DashboardAutomation'))
const DashboardAudit = lazy(() => import('./pages/DashboardAudit'))
const Account = lazy(() => import('./pages/Account'))
const DigestUnsubscribe = lazy(() => import('./pages/DigestUnsubscribe'))
const Login = lazy(() => import('./pages/Login'))
const Verify = lazy(() => import('./pages/Verify'))
const Reset = lazy(() => import('./pages/Reset'))
const AuthCallback = lazy(() => import('./pages/AuthCallback'))
const NotFound = lazy(() => import('./pages/NotFound'))

/**
 * The chunk for a route is small, but it still arrives over a network. Reserve
 * the viewport and say what is happening rather than letting the page collapse
 * to a blank strip between two routes.
 */
function RouteFallback() {
  return (
    <div
      aria-busy="true"
      aria-live="polite"
      style={{
        minHeight: '60vh',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        fontFamily: "'Source Sans 3', system-ui, -apple-system, 'Segoe UI', sans-serif",
        fontSize: '0.95rem',
        color: '#6b7280',
      }}
    >
      Loading…
    </div>
  )
}

function ProtectedRoute({ children }: { children: React.ReactNode }) {
  const token = localStorage.getItem('token')
  const location = useLocation()
  if (!token) {
    const next = `${location.pathname}${location.search}`
    return <Navigate to={`/login?next=${encodeURIComponent(next)}`} replace />
  }
  return <>{children}</>
}

/**
 * A route change should read as a route change.
 *
 * <p>Without this, clicking a footer link while scrolled to the bottom keeps
 * the new page at the old scroll offset. The URL changes, the page renders,
 * and the visitor sees the middle of it — which looks exactly like a dead
 * link. A hash still wins, so Method's section links keep working.
 */
function ScrollToTop() {
  const { pathname, hash } = useLocation()

  useEffect(() => {
    if (!hash) {
      window.scrollTo(0, 0)
      return
    }

    // A lazy route renders after this effect runs, so the target can be absent
    // on the first frame. Retry until the page mounts, then give up and show the
    // top rather than leaving the visitor parked mid-page.
    const id = hash.slice(1)
    let frame = 0
    let cancelled = false

    const scroll = () => {
      if (cancelled) return
      const target = document.getElementById(id)
      if (target) {
        target.scrollIntoView()
        return
      }
      if (frame++ < 120) {
        requestAnimationFrame(scroll)
      } else {
        window.scrollTo(0, 0)
      }
    }

    scroll()
    return () => {
      cancelled = true
    }
  }, [pathname, hash])

  return null
}

export default function App() {
  return (
    <>
      <Analytics />
      <AnalyticsConsent />
      <RouteMeta />
      <ScrollToTop />
      <Suspense fallback={<RouteFallback />}>
        <Routes>
          <Route path="/login" element={<Login />} />
          <Route path="/verify" element={<Verify />} />
          <Route path="/reset" element={<Reset />} />
          <Route path="/auth/callback" element={<AuthCallback />} />

          <Route element={<Layout />}>
            <Route path="/" element={<Home />} />
            <Route
              path="/evaluate"
              element={
                <ProtectedRoute>
                  <Evaluate />
                </ProtectedRoute>
              }
            />
            <Route
              path="/report"
              element={
                <ProtectedRoute>
                  <Report />
                </ProtectedRoute>
              }
            />
            <Route
              path="/jobs"
              element={
                <ProtectedRoute>
                  <Jobs />
                </ProtectedRoute>
              }
            />
            <Route
              path="/jobs/import"
              element={
                <ProtectedRoute>
                  <ImportJobs />
                </ProtectedRoute>
              }
            />
            <Route path="/sourcing" element={<Navigate to="/jobs" replace />} />
            <Route path="/role-library" element={<RoleLibrary />} />
            <Route
              path="/tracker"
              element={
                <ProtectedRoute>
                  <Tracker />
                </ProtectedRoute>
              }
            />
            <Route
              path="/account"
              element={
                <ProtectedRoute>
                  <Account />
                </ProtectedRoute>
              }
            />
            <Route path="/dashboard" element={<Navigate to="/dashboard/automation" replace />} />
            <Route
              path="/dashboard/automation"
              element={
                <ProtectedRoute>
                  <DashboardAutomation />
                </ProtectedRoute>
              }
            />
            <Route
              path="/dashboard/audit"
              element={
                <ProtectedRoute>
                  <DashboardAudit />
                </ProtectedRoute>
              }
            />
            <Route
              path="/dashboard/subscription"
              element={
                <ProtectedRoute>
                  <Billing />
                </ProtectedRoute>
              }
            />
            <Route path="/billing" element={<Navigate to="/dashboard/subscription" replace />} />
            <Route path="/method" element={<Method />} />
            <Route path="/anatomy" element={<Anatomy />} />
            <Route path="/field-guide" element={<FieldGuide />} />
            <Route path="/about" element={<About />} />
            <Route path="/about-us" element={<Navigate to="/about" replace />} />
            <Route path="/pricing" element={<Pricing />} />
            <Route path="/privacy" element={<Privacy />} />
            <Route path="/terms" element={<Terms />} />
            <Route path="/dpa" element={<DPA />} />
            <Route path="/digest/unsubscribe" element={<DigestUnsubscribe />} />
            <Route path="*" element={<NotFound />} />
          </Route>
        </Routes>
      </Suspense>
    </>
  )
}
