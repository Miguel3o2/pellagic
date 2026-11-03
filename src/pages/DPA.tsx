import { Link } from 'react-router-dom'

/**
 * A generic data processing addendum draft, not legal advice.
 *
 * The customer-facing terms live in Terms.tsx. This page exists because a
 * business customer needs a data-processing instrument before it can send
 * candidate data through the service, and the launch checklist should have one
 * obvious place to finish rather than a route that silently does not exist.
 */
export default function DPA() {
  return (
    <div className="page legal">
      <div className="page-head">
        <p className="eyebrow">Legal</p>
        <h1>Data Processing Addendum</h1>
        <p className="lede">
          The terms that apply when a business customer uses Pelagic to process personal data. This is a
          generic draft for legal review, not legal advice.
        </p>
      </div>

      <div className="legal-draft" role="note">
        <strong>Draft for legal review.</strong> Replace every bracketed placeholder, confirm the
        controller/processor roles and governing law, and have counsel review this document before it is
        presented as binding. Last updated: 3 November 2026.
      </div>

      <div className="legal-body">
        <section>
          <h2>1. Parties and roles</h2>
          <p>
            This Data Processing Addendum (“DPA”) forms part of the agreement between{' '}
            <strong>[Company legal name]</strong>, whose registered address is{' '}
            <strong>[registered address]</strong> (“Pelagic”, “we”, “us”), and the business customer that
            accepts it (“Customer”, “you”). It applies when Pelagic processes personal data on the
            Customer’s behalf in providing the service described at <Link to="/terms">Terms of Service</Link>.
          </p>
          <p>
            The Customer is the controller and Pelagic is the processor, except where Pelagic determines
            the purpose and means of processing for its own account, security, billing or legal
            obligations, in which case Pelagic acts as a controller for that processing.
          </p>
        </section>

        <section>
          <h2>2. Definitions</h2>
          <ul>
            <li>
              <strong>Applicable Data Protection Law</strong> means the data protection and privacy laws
              that apply to the processing under this DPA, including, where applicable, the UK GDPR and
              the EU GDPR.
            </li>
            <li>
              <strong>Personal Data</strong> means information relating to an identified or identifiable
              natural person that Pelagic processes on the Customer’s behalf.
            </li>
            <li>
              <strong>Processing</strong> has the meaning given in Applicable Data Protection Law and
              includes collecting, storing, using, disclosing, deleting and otherwise handling Personal
              Data.
            </li>
            <li>
              <strong>Subprocessor</strong> means a third party engaged by Pelagic to process Personal
              Data on the Customer’s behalf.
            </li>
            <li>
              <strong>Security Incident</strong> means a breach of security leading to the accidental or
              unlawful destruction, loss, alteration, unauthorised disclosure of, or access to, Personal
              Data.
            </li>
          </ul>
        </section>

        <section>
          <h2>3. Scope and details of processing</h2>
          <p>
            The subject matter of the processing is the Pelagic resume evaluation, sourcing, tracker,
            application-preparation and browser-executor service. The duration is the term of the
            agreement, plus the deletion and retention periods described below.
          </p>
          <ul>
            <li>
              <strong>Nature and purpose.</strong> Scoring a resume against a posting, explaining the
              evidence, sourcing public roles, maintaining a tracker, preparing application packets and
              supporting the browser executor.
            </li>
            <li>
              <strong>Categories of Personal Data.</strong> Candidate name, contact details, resume and
              employment history, application answers, saved roles, application status, and the outcomes
              reported by the browser extension. The service is not designed to process special-category
              data, and the Customer must not submit it unless the parties have agreed otherwise in
              writing.
            </li>
            <li>
              <strong>Categories of data subjects.</strong> The Customer’s authorised users and the
              candidates whose data the Customer submits.
            </li>
          </ul>
        </section>

        <section>
          <h2>4. Customer obligations</h2>
          <p>
            The Customer will comply with Applicable Data Protection Law, provide any notices and obtain
            any consents required for the processing, and ensure it has a lawful basis for submitting
            Personal Data to Pelagic. The Customer will not submit special-category data or other
            sensitive data unless the parties have agreed to it in writing and Pelagic has confirmed the
            safeguards.
          </p>
        </section>

        <section>
          <h2>5. Pelagic obligations</h2>
          <p>
            Pelagic will process Personal Data only on the Customer’s documented instructions, including
            the instructions in this DPA and the product settings the Customer controls, unless required
            to do otherwise by law. Pelagic will:
          </p>
          <ul>
            <li>ensure that personnel who access Personal Data are bound by confidentiality obligations;</li>
            <li>implement appropriate technical and organisational measures to protect Personal Data;</li>
            <li>assist the Customer, so far as reasonably possible, with data subject requests and with the Customer’s own compliance obligations;</li>
            <li>notify the Customer without undue delay after becoming aware of a Security Incident affecting Personal Data;</li>
            <li>delete or return Personal Data at the end of the provision of the services, as described below; and</li>
            <li>make available the information reasonably necessary to demonstrate compliance with this DPA.</li>
          </ul>
        </section>

        <section>
          <h2>6. Subprocessors</h2>
          <p>
            The Customer authorises Pelagic to engage Subprocessors to provide the service, including
            hosting, database, email delivery, payment processing, product analytics and, only when the
            Customer presses an AI action, AI model providers. A current list of Subprocessors is
            available on request at <strong>[privacy contact email]</strong>.
          </p>
          <p>
            Pelagic will impose data-protection obligations on each Subprocessor that are no less
            protective than those in this DPA, and remains responsible for the Subprocessor’s performance
            of those obligations. Pelagic will give the Customer reasonable notice of a new Subprocessor
            that materially changes the processing, and the Customer may object on reasonable
            data-protection grounds.
          </p>
        </section>

        <section>
          <h2>7. International transfers</h2>
          <p>
            Where Pelagic transfers Personal Data outside the country or region in which it was collected,
            it will use an appropriate transfer mechanism required by Applicable Data Protection Law,
            such as an adequacy decision or standard contractual clauses. The Customer can request more
            information about the safeguards used for a particular transfer.
          </p>
        </section>

        <section>
          <h2>8. Data subject requests</h2>
          <p>
            Pelagic will promptly tell the Customer if it receives a request from a data subject to
            access, correct, delete, restrict or object to the processing of that person’s Personal Data,
            and will not respond to the request itself unless the Customer authorises it or the law
            requires a response. Pelagic will provide reasonable assistance so the Customer can respond
            within the required time.
          </p>
        </section>

        <section>
          <h2>9. Security incidents</h2>
          <p>
            Pelagic will notify the Customer without undue delay after becoming aware of a Security
            Incident affecting Personal Data. The notice will describe, so far as known at the time, the
            nature of the incident, the categories and approximate volume of data affected, the likely
            consequences, and the measures taken or proposed. Notification is not an admission of fault,
            and Pelagic will take reasonable steps to contain, investigate and remediate the incident.
          </p>
        </section>

        <section>
          <h2>10. Deletion and return</h2>
          <p>
            On termination of the agreement, Pelagic will delete or return Personal Data at the
            Customer’s choice, except where retention is required by law or for legitimate backup,
            security, billing or dispute purposes. The current product retention periods are described in
            the <Link to="/privacy">Privacy Policy</Link>. Backup copies may persist for a limited period
            before they are overwritten.
          </p>
        </section>

        <section>
          <h2>11. Audits</h2>
          <p>
            Pelagic will make available the information reasonably necessary to demonstrate compliance
            with this DPA. If the Customer requires an audit, the parties will agree the scope, timing and
            confidentiality arrangements in advance. An audit must not compromise the security or
            confidentiality of other customers’ data, and the Customer will bear its own costs unless the
            audit reveals a material breach by Pelagic.
          </p>
        </section>

        <section>
          <h2>12. Liability and term</h2>
          <p>
            Each party’s liability under this DPA is subject to the limitations and exclusions in the
            agreement between the parties, except where Applicable Data Protection Law does not allow
            those limits. This DPA starts on <strong>[DPA effective date]</strong> and continues for as
            long as Pelagic processes Personal Data on the Customer’s behalf.
          </p>
        </section>

        <section>
          <h2>13. Governing law and contact</h2>
          <p>
            This DPA is governed by the laws of <strong>[governing law]</strong>, and the courts of{' '}
            <strong>[jurisdiction]</strong> have exclusive jurisdiction, except where mandatory consumer
            or data-protection law provides otherwise. Questions about this DPA: <strong>[legal contact email]</strong>,{' '}
            <strong>[postal address]</strong>. Security questions: <strong>[security contact email]</strong>.
          </p>
          <p>
            See also our <Link to="/privacy">Privacy Policy</Link> and{' '}
            <Link to="/terms">Terms of Service</Link>.
          </p>
        </section>
      </div>
    </div>
  )
}
