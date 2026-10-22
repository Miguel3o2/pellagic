import { Component, type ReactNode } from 'react'

interface Props {
  children: ReactNode
}

interface State {
  error: Error | null
}

/**
 * A render error in React 18 takes the whole tree down. The result here was a
 * blank page: the nav disappeared, clicking a link still changed the URL, and
 * nothing on screen said why. This keeps a frame around the failure and gives
 * the visitor a way out, instead of an empty document that looks like a page
 * that never loaded.
 *
 * <p>It sits outside the router on purpose: whatever threw, the fallback cannot
 * depend on the router having survived it, so the links are plain anchors.
 */
export default class ErrorBoundary extends Component<Props, State> {
  state: State = { error: null }

  static getDerivedStateFromError(error: Error): State {
    return { error }
  }

  componentDidCatch(error: Error, info: { componentStack?: string | null }) {
    console.error('Pelagic interface error', error, info.componentStack)
  }

  render() {
    const { error } = this.state
    if (!error) return this.props.children

    return (
      <div className="page">
        <div className="page-head">
          <p className="eyebrow">Interface error</p>
          <h1>This page stopped before it finished drawing.</h1>
          <p className="lede">
            Something threw while the screen was being rendered. Nothing was lost — saved roles live on the
            server, and an unsaved evaluation stays in this tab — but this view cannot continue.
          </p>
        </div>

        <div className="empty">
          <h3>{error.message || 'Unknown render error'}</h3>
          <p className="small">
            Reloading usually clears it. If it returns on the same page, the message above is the thing to
            report.
          </p>
          <div className="row">
            <button type="button" className="btn" onClick={() => window.location.reload()}>
              Reload the page
            </button>
            <a className="btn ghost" href="/">
              Back to the home page
            </a>
          </div>
        </div>
      </div>
    )
  }
}
