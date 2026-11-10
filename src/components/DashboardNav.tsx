import { NavLink } from 'react-router-dom'

/**
 * The account's control room, not a second product.
 *
 * <p>The queue and the plan are the two things a customer changes after
 * checkout, so they get their own small rail instead of being buried in the
 * marketing header. Audit is the read-only record of what the queue did, and
 * Account stays one click away because it owns the profile and resume the
 * queue depends on.
 */
export default function DashboardNav() {
  return (
    <aside className="dash-rail" aria-label="Account dashboard">
      <div className="dash-rail-head">
        <span className="eyebrow">Control room</span>
        <p className="meta">The queue, its history, the plan, and the answers behind them.</p>
      </div>
      <nav>
        <NavLink to="/dashboard/automation">
          <span>Automation</span>
          <small>Packets, queue and the review gate</small>
        </NavLink>
        <NavLink to="/dashboard/audit">
          <span>Audit</span>
          <small>Packet hashes, confirmations and outcomes</small>
        </NavLink>
        <NavLink to="/dashboard/subscription">
          <span>Plan &amp; quota</span>
          <small>Allowance, billing and the standing instruction</small>
        </NavLink>
        <NavLink to="/account">
          <span>Account</span>
          <small>Profile, resume versions and application answers</small>
        </NavLink>
      </nav>
      <p className="dash-rail-note">
        The server prepares and freezes a packet. The extension is the only thing that submits it,
        in your signed-in browser.
      </p>
    </aside>
  )
}
