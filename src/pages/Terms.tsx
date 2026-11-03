import { Link } from 'react-router-dom'

/**
 * Generic terms draft. The business, jurisdiction, refund position and contact
 * details are placeholders on purpose; counsel should settle them before the
 * page is presented as binding.
 */
export default function Terms() {
  return (
    <div className="page legal">
      <div className="page-head">
        <p className="eyebrow">Legal</p>
        <h1>Terms of Service</h1>
        <p className="lede">
          The rules for using Pelagic, including scoring, sourcing, automation and paid plans. This is a
          generic draft for legal review, not legal advice.
        </p>
      </div>

      <div className="legal-draft" role="note">
        <strong>Draft for legal review.</strong> Replace every bracketed placeholder, confirm the
        governing law and refund position, and have counsel review this document before publishing it.
        Last updated: 30 October 2026.
      </div>

      <div className="legal-body">
        <section>
          <h2>1. Agreement</h2>
          <p>
            These terms are between you and <strong>[Company legal name]</strong> (“Pelagic”, “we”, “us”).
            By creating an account or using the service, you agree to these terms and to our{' '}
            <Link to="/privacy">Privacy Policy</Link>. If you do not agree, do not use Pelagic. If you use
            Pelagic for an employer or other organization, you confirm you have authority to bind it.
          </p>
        </section>

        <section>
          <h2>2. The service</h2>
          <p>
            Pelagic scores a resume against a specific job posting, explains the evidence, reports missing
            skills as gaps, helps maintain a tracker, sources public roles, and can prepare or execute
            applications through a browser extension. Scores are deterministic product output, not a
            prediction of whether an employer will interview or hire you. We may change, suspend or
            discontinue features, but we will not misrepresent what a feature does.
          </p>
        </section>

        <section>
          <h2>3. Accounts</h2>
          <p>
            You must provide accurate account information, keep your password and device secure, and tell us
            promptly if you suspect unauthorized access. You are responsible for activity under your account.
            Sign-up may be limited to certain email domains during a pilot. We may refuse or terminate
            accounts that violate these terms or create risk for other users or third parties.
          </p>
        </section>

        <section>
          <h2>4. Your content</h2>
          <p>
            You retain ownership of the resume, job postings, application answers and other content you
            submit. You grant us a limited licence to host, process and display that content only to provide
            the service, secure it, and comply with law. You confirm you have the right to submit it and that
            it does not infringe another person’s rights. You are responsible for reviewing every generated
            document before sending it to an employer.
          </p>
        </section>

        <section>
          <h2>5. Optional corpus</h2>
          <p>
            The optional resume corpus is off by default. If you tick the consent box on a submission, you
            allow us to store that resume text encrypted, derive de-identified keyword observations, and use
            those observations to measure which terms are effective. Consent is per submission. You can
            withdraw it by deleting the sample or your account, subject to backup and legal retention.
          </p>
        </section>

        <section>
          <h2>6. Acceptable use</h2>
          <p>You must not:</p>
          <ul>
            <li>submit content you do not have the right to use, or misrepresent your experience;</li>
            <li>use Pelagic to harass, discriminate, spam or deceive employers or job boards;</li>
            <li>attempt to bypass CAPTCHAs, access controls, rate limits or anti-bot measures;</li>
            <li>scrape, reverse engineer or overload the service except as permitted by law;</li>
            <li>upload malware, interfere with other accounts, or use the service for unlawful activity;</li>
            <li>resell or white-label the service without a written agreement.</li>
          </ul>
        </section>

        <section>
          <h2>7. Automation and third-party sites</h2>
          <p>
            Automation is a standing instruction you can turn on and off. The browser extension fills and
            submits forms in your own signed-in browser session; the server does not submit forms. You remain
            responsible for each application, for the accuracy of your answers, and for complying with the
            terms of the employer or job board. Pelagic may stop and hand control back when a form contains
            a CAPTCHA, a required question it cannot answer, a consent checkbox or another ambiguity. We do
            not guarantee that a third-party site will accept an application or that automation will work on
            every site.
          </p>
        </section>

        <section>
          <h2>8. AI features</h2>
          <p>
            AI editing and suggestions are optional and advisory. They may be unavailable, may produce
            incorrect text, and are subject to evidence gates intended to prevent invented experience. You
            must review any AI output before using it. The deterministic score and verdict remain the product
            score; an AI second opinion does not replace them.
          </p>
        </section>

        <section>
          <h2>9. Plans and billing</h2>
          <p>
            Free, Starter and Pro allowances are described on the pricing page. Paid plans are billed through
            Stripe when billing is enabled. Prices are in <strong>[currency]</strong> and exclude applicable
            taxes unless stated otherwise. Subscriptions renew automatically at the interval shown at
            checkout until cancelled. You can cancel through the billing portal; cancellation stops future
            renewals but does not automatically refund the current period. Refunds are handled as described
            at checkout and as required by law. We may change prices with notice before your next renewal.
            Stripe processes payment details; we do not store full card numbers.
          </p>
        </section>

        <section>
          <h2>10. Intellectual property</h2>
          <p>
            Pelagic, its scoring method, software, design and documentation are owned by us or our licensors.
            These terms do not transfer ownership. You may use the service for your own job search or internal
            hiring work, but not copy, resell or create a competing service from it without permission.
          </p>
        </section>

        <section>
          <h2>11. Feedback</h2>
          <p>
            If you send feedback, you allow us to use it without restriction or compensation. Do not send
            confidential information you expect us to keep secret unless we have agreed in writing.
          </p>
        </section>

        <section>
          <h2>12. Suspension and termination</h2>
          <p>
            You can stop using Pelagic or delete your account at any time. We may suspend or terminate access
            if you breach these terms, if required by law, or if continuing would create security or legal
            risk. On termination, your right to use the service ends. Provisions that by their nature should
            survive (including payment, disclaimers, liability and governing law) will survive.
          </p>
        </section>

        <section>
          <h2>13. Disclaimers</h2>
          <p>
            The service is provided “as is” and “as available”. To the maximum extent permitted by law, we
            disclaim implied warranties of merchantability, fitness for a particular purpose and
            non-infringement. We do not guarantee interviews, offers, employment, sourcing coverage,
            application delivery or uninterrupted availability.
          </p>
        </section>

        <section>
          <h2>14. Limitation of liability</h2>
          <p>
            To the maximum extent permitted by law, we are not liable for indirect, incidental, special,
            consequential or punitive damages, or for lost profits, opportunities, data or goodwill. Our
            aggregate liability for claims relating to the service is limited to the greater of the amount
            you paid us in the twelve months before the claim or <strong>[liability floor]</strong>. Nothing
            in these terms limits liability that cannot lawfully be limited.
          </p>
        </section>

        <section>
          <h2>15. Indemnity</h2>
          <p>
            You will defend and indemnify us against claims arising from your content, your use of the
            service in breach of these terms, or your violation of another person’s rights, to the extent
            permitted by law.
          </p>
        </section>

        <section>
          <h2>16. Governing law and disputes</h2>
          <p>
            These terms are governed by the laws of <strong>[jurisdiction]</strong>, without regard to
            conflict-of-law rules. The courts of <strong>[venue]</strong> have exclusive jurisdiction, except
            where consumer law gives you the right to sue in your local courts. Before filing a claim, contact
            us at <strong>[legal contact email]</strong> so we can try to resolve the issue.
          </p>
        </section>

        <section>
          <h2>17. Changes</h2>
          <p>
            We may update these terms as the product or law changes. We will post the new version here and,
            for material changes, provide a prominent notice or contact you before the change takes effect.
            Continued use after the effective date means you accept the updated terms.
          </p>
        </section>

        <section>
          <h2>18. Contact</h2>
          <p>
            Questions about these terms: <strong>[legal contact email]</strong>,{' '}
            <strong>[postal address]</strong>. See also our <Link to="/privacy">Privacy Policy</Link> and{' '}
            <Link to="/dpa">Data Processing Addendum</Link>.
          </p>
        </section>
      </div>
    </div>
  )
}
