import { Link } from 'react-router-dom'

const LOGO = '/images/cfe1591b1db68bfda905998882f79894.jpg'

/**
 * The auth split hides its art panel on small screens. Keep the product
 * identifiable there without adding a second header to the form page.
 */
export default function AuthBrand() {
  return (
    <Link to="/" className="auth-mobile-brand" aria-label="Pelagic home">
      <img src={LOGO} alt="" />
      <span className="brand-name">Pelagic</span>
    </Link>
  )
}
