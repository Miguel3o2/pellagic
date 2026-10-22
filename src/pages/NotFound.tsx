import { Link } from 'react-router-dom'

export default function NotFound() {
  return (
    <div className="page">
      <div className="page-head">
        <p className="eyebrow">404</p>
        <h1>We couldn't find that page.</h1>
        <p className="lede">
          The link may be broken or the page may have moved. Head back to a place that exists.
        </p>
      </div>
      <div className="row">
        <Link className="btn" to="/">
          Back to home
        </Link>
        <Link className="btn ghost" to="/evaluate">
          Evaluate a role
        </Link>
      </div>
    </div>
  )
}
