import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router-dom'
import App from './App'
import ErrorBoundary from './components/ErrorBoundary'
import { initAnalytics } from './lib/analytics'
import './fonts.css'
import './index.css'

initAnalytics()

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <ErrorBoundary>
      {/*
        Router transitions buy nothing here — there are no loaders to keep
        pending — and they cost something real: the URL changes inside a
        transition while the view waits for React to commit it. On a hidden or
        throttled tab that wait is unbounded, which reads as "the link did
        nothing". Urgent navigation makes the click and the page the same event.
      */}
      <BrowserRouter useTransitions={false}>
        <App />
      </BrowserRouter>
    </ErrorBoundary>
  </StrictMode>,
)
