import { Link } from 'react-router-dom'

/**
 * A generic privacy policy draft, not legal advice.
 *
 * The placeholders are deliberate: the operating entity, address, jurisdiction
 * and contact details have to be supplied by the business, and counsel should
 * review the whole document before it is published. Keeping the draft in the
 * app now means the routes and footer links exist, and the launch checklist has
 * one obvious place to finish rather than a page that silently does not exist.
 */
export default function Privacy() {
  return (
    <div className="page legal">
      <div className="page-head">
        <p className="eyebrow">Legal</p>
        <h1>Privacy Policy</h1>
        <p className="lede">
          How Pelagic handles account, resume and application data. This is a generic draft for legal
          review, not legal advice.
        </p>
      </div>

      <div className="legal-draft" role="note">
        <strong>Draft for legal review.</strong> Replace every bracketed placeholder, confirm the
        operating entity and jurisdiction, and have counsel review this document before publishing it.
        Last updated: 30 October 2026.
      </div>

      <div className="legal-body">
        <section>
          <h2>1. Who we are</h2>
          <p>
            Pelagic is operated by <strong>[Company legal name]</strong>, whose registered address is{' '}
            <strong>[registered address]</strong> (“Pelagic”, “we”, “us”). For privacy questions, contact{' '}
            <strong>[privacy contact email]</strong>. If you are in the European Economic Area or the
            United Kingdom, we are the controller of the personal data described below unless a
            particular service says otherwise.
          </p>
        </section>

        <section>
          <h2>2. What we collect</h2>
          <p>We collect the following categories of information when you use Pelagic:</p>
          <ul>
            <li>
              <strong>Account data.</strong> Your name, email address, sign-in provider, password hash,
              verification status, account creation time and last sign-in time.
            </li>
            <li>
              <strong>Resume and evaluation data.</strong> Resume text or files you paste or upload, job
              postings you evaluate, scores, evidence quotes, gap lists, ATS checks, suggested actions and
              generated documents.
            </li>
            <li>
              <strong>Tracker and application data.</strong> Roles you save, application status, notes,
              follow-up dates, application answers, prepared application packets and the outcomes reported
              by the browser extension.
            </li>
            <li>
              <strong>Optional resume corpus data.</strong> If you explicitly opt in on an evaluation, the
              resume text you submitted and de-identified keyword observations. The corpus is encrypted at
              rest, linked to your account by a one-way hash, and kept for the retention period shown in
              the product (currently 365 days).
            </li>
            <li>
              <strong>Payment data.</strong> If paid plans are enabled, our payment processor collects your
              billing details. We receive identifiers, plan, subscription status and limited transaction
              information. We do not store full card numbers.
            </li>
            <li>
              <strong>Analytics data.</strong> If product analytics is enabled, we record events such as
              page views, sign-up completion, evaluation completion and resume editing, together with an
              anonymous browser identifier and technical information such as the page path and referrer.
              We do not send resume text, job descriptions or email addresses to the analytics provider.
            </li>
            <li>
              <strong>Support and security data.</strong> Messages you send us, and logs needed to operate,
              secure and debug the service.
            </li>
          </ul>
        </section>

        <section>
          <h2>3. How we use it</h2>
          <ul>
            <li>To create and secure your account, verify your email and sign you in.</li>
            <li>To score your resume against a posting, explain the result and generate documents you ask for.</li>
            <li>To run sourcing, the tracker, application preparation and the browser extension executor.</li>
            <li>To store and use the optional resume corpus only when you have opted in, and only to measure which keywords are effective enough to inform future suggestions.</li>
            <li>To process subscriptions, invoices and cancellations if paid plans are enabled.</li>
            <li>To understand activation and improve the product, using aggregated or event-level analytics.</li>
            <li>To prevent abuse, enforce our terms, troubleshoot failures and comply with legal obligations.</li>
          </ul>
          <p>
            We do not sell personal data. We do not use your resume or application content to train a
            general-purpose model, and we do not add your resume to the optional corpus unless you tick the
            consent box on that submission.
          </p>
        </section>

        <section>
          <h2>4. Legal bases</h2>
          <p>
            Where data protection law requires a legal basis, we rely on: performance of our contract with
            you (providing the service); our legitimate interests (security, product improvement and
            preventing abuse); consent (the optional resume corpus and, where required, analytics or
            marketing); and legal obligation (tax, accounting and lawful requests). You can withdraw
            consent at any time without affecting processing that happened before withdrawal.
          </p>
        </section>

        <section>
          <h2>5. Who we share it with</h2>
          <p>
            We use service providers that process data on our instructions. Depending on the deployment,
            these may include hosting and database providers, email delivery, AI model providers (only when
            you press an AI action), Stripe for payments, PostHog for product analytics, and the public job
            boards and employer sites that sourcing reads. We may also disclose data if required by law, to
            protect rights or safety, or as part of a merger or acquisition. A current list of subprocessors
            is available on request at <strong>[privacy contact email]</strong>.
          </p>
        </section>

        <section>
          <h2>6. Retention</h2>
          <p>
            Account and tracker data are kept until you delete your account or ask us to delete them.
            Resume versions are capped at the newest twenty. Optional corpus samples are deleted after the
            published retention period or when you delete your account. Application usage records are kept
            for quota, audit and dispute purposes. Billing records are kept as long as tax and accounting
            law requires. Analytics data is kept according to the provider’s retention settings. Backup
            copies may persist for a limited period after deletion.
          </p>
        </section>

        <section>
          <h2>7. Security</h2>
          <p>
            We use encryption in transit, access controls, password hashing and encryption at rest for the
            optional corpus. No service is perfectly secure, so we cannot promise that unauthorized access
            will never happen. If we become aware of a breach that affects your rights, we will notify you
            and the relevant authority as required by law.
          </p>
        </section>

        <section>
          <h2>8. Your rights</h2>
          <p>
            Depending on where you live, you may have the right to access, correct, delete, export, restrict
            or object to processing of your personal data, and to withdraw consent. You can download a copy
            of your account data and delete your account in the product. You can also contact us at{' '}
            <strong>[privacy contact email]</strong>. We may need to verify your identity before acting. You
            may complain to your local data protection authority.
          </p>
        </section>

        <section>
          <h2>9. Cookies and local storage</h2>
          <p>
            Pelagic uses browser storage for essential functions: the signed-in session token, the display
            name and a draft resume in the evaluation workspace. We do not use advertising cookies.
          </p>
          <p>
            Product analytics is off by default. If the operator has configured it, a first-visit prompt
            asks whether to allow anonymous usage events; nothing is sent and no analytics identifier is
            stored unless you allow it. You can change that choice at any time on the account page.
            Clearing browser storage removes the identifier and signs you out.
          </p>
        </section>

        <section>
          <h2>10. International transfers</h2>
          <p>
            Our providers may process data in countries other than yours. Where required, we use appropriate
            safeguards such as standard contractual clauses or an adequacy decision. Contact us for more
            information about the safeguards used for a particular transfer.
          </p>
        </section>

        <section>
          <h2>11. Children</h2>
          <p>
            Pelagic is for adults seeking employment. It is not directed to children under 16, and we do not
            knowingly collect their personal data. If you believe a child has provided data, contact us and
            we will delete it.
          </p>
        </section>

        <section>
          <h2>12. Changes</h2>
          <p>
            We may update this policy as the product or the law changes. We will post the new version here
            and, for material changes, provide a prominent notice or contact you before the change takes
            effect. The “last updated” date above shows when this draft changed.
          </p>
        </section>

        <section>
          <h2>13. Contact</h2>
          <p>
            Questions, requests and complaints: <strong>[privacy contact email]</strong>,{' '}
            <strong>[postal address]</strong>. Our EU/UK representative, if one is required, is{' '}
            <strong>[representative name and address]</strong>.
          </p>
          <p>
            See also our <Link to="/terms">Terms of Service</Link> and{' '}
            <Link to="/dpa">Data Processing Addendum</Link>.
          </p>
        </section>
      </div>
    </div>
  )
}
