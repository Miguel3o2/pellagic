import { useEffect, useRef } from 'react'
import { useLocation } from 'react-router-dom'
import { trackPageview } from '../lib/analytics'

/**
 * One pageview per committed route. The ref prevents React StrictMode's
 * development double-effect from sending the same page twice.
 */
export default function Analytics() {
  const location = useLocation()
  const lastPath = useRef<string | null>(null)

  useEffect(() => {
    const path = `${location.pathname}${location.search}`
    if (lastPath.current === path) return
    lastPath.current = path
    trackPageview(path)
  }, [location.pathname, location.search])

  return null
}
