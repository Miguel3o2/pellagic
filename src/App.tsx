import { useEffect } from 'react'
import { Route, Routes, Navigate, useLocation } from 'react-router-dom'
import Analytics from './components/Analytics'
import AnalyticsConsent from './components/AnalyticsConsent'
import RouteMeta from './components/RouteMeta'
import Layout from './components/Layout'
import Home from './pages/Home'
import Evaluate from './pages/Evaluate'
import Report from './pages/Report'
import Jobs from './pages/Jobs'
import ImportJobs from './pages/ImportJobs'
import RoleLibrary from './pages/RoleLibrary'
import Tracker from './pages/Tracker'
import Method from './pages/Method'
import Anatomy from './pages/Anatomy'
import FieldGuide from './pages/FieldGuide'
import About from './pages/About'
import Pricing from './pages/Pricing'
import Privacy from './pages/Privacy'
import Terms from './pages/Terms'
import DPA from './pages/DPA'
import Billing from './pages/Billing'
import DashboardAutomation from './pages/DashboardAutomation'
import DashboardAudit from './pages/DashboardAudit'
import Account from './pages/Account'
import Login from './pages/Login'
import Verify from './pages/Verify'
import Reset from './pages/Reset'
import AuthCallback from './pages/AuthCallback'
import NotFound from './pages/NotFound'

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
    if (hash) {
      const target = document.getElementById(hash.slice(1))
      if (target) {
        target.scrollIntoView()
        return
      }
    }
    window.scrollTo(0, 0)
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
          <Route path="*" element={<NotFound />} />
        </Route>
      </Routes>
    </>
  )
}
