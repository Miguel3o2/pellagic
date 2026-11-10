import { Link } from 'react-router-dom'

const PRINCIPLES = [
  {
    number: '01',
    title: 'Evidence over eloquence.',
    body: 'Every axis carries a rationale. Every matched term carries the sentence it came from. If we cannot quote it, we do not claim it.',
    note: 'The report is the argument.',
  },
  {
    number: '02',
    title: 'Gaps stay gaps.',
    body: 'A missing skill is reported as missing. The editor can re-order real work and canonicalise a term you already used; it cannot manufacture the experience behind it.',
    note: 'No invented experience.',
  },
  {
    number: '03',
    title: 'The score is deterministic.',
    body: 'The same resume and the same posting always produce the same number. The weights are published, and the arithmetic is on the page.',
    note: 'A repeatable reading, not a mood.',
  },
  {
    number: '04',
    title: 'AI is a second opinion.',
    body: 'The assistant can suggest an edit, but it is advisory and opt-in. The product score is the deterministic one, and the evidence stays in front of you.',
    note: 'Never the judge.',
  },
  {
    number: '05',
    title: 'The decision stays human.',
    body: 'A score cannot see a referral, a portfolio, a conversation or the timing of a role. It informs the application; it does not make it.',
    note: 'You send the application.',
  },
]

const BUILD = [
  {
    label: 'One scorer',
    title: 'Client and server agree.',
    body: 'The role library and anatomy page score the sample resume in the browser. The workspace posts the same input to the API. The two implementations are kept identical, rounding included.',
  },
  {
    label: 'Five axes',
    title: 'The weights are visible.',
    body: 'Skills, experience, stack, seniority and domain. Every report shows the axis score, its weight and its contribution to the final number.',
  },
  {
    label: 'Optional AI',
    title: 'A second opinion, never the product score.',
    body: 'The assistant is gated by measured keyword evidence and can only work from evidence that is already on the resume. The deterministic score remains the guard.',
  },
]

const WONT = [
  'Invent experience the resume does not contain.',
  'Hide the weights or the arithmetic behind a single percentage.',
  'Call a missing skill a match because a model is confident.',
  'Let an AI rewrite the truth of a career.',
  'Sell a score as a promise about an outcome.',
]

const AUDIENCE = [
  {
    label: 'Career switchers',
    title: 'Translate what carries over.',
    body: 'The score separates the skills you can bring now from the ones the posting still expects you to learn. It gives the transition a vocabulary instead of a shrug.',
  },
  {
    label: 'Returners',
    title: 'Make the gap legible.',
    body: 'A break is not a blank. The report can show the experience that still counts, and name the parts of the posting that need a direct answer.',
  },
  {
    label: 'Anyone applying this week',
    title: 'Read the posting before the rewrite.',
    body: 'Before spending an evening on a letter, see which requirements are central, which are boilerplate, and where the resume already has evidence.',
  },
]

const FAQ = [
  {
    question: 'Is Pelagic an ATS?',
    answer:
      'No. An applicant tracking system screens candidates for an employer. Pelagic reads one posting and one resume for the person applying, then shows the evidence behind each axis. It does not submit applications or rank candidates for anyone else.',
  },
  {
    question: 'Does it write experience I do not have?',
    answer:
      'No. The editor can re-order real work and use the posting’s vocabulary for a skill you already show. It cannot add a job, a project, a tool or a year that is not in the document. Missing requirements stay visible as gaps.',
  },
  {
    question: 'Why is the score deterministic?',
    answer:
      'The product score is arithmetic over five published axes: skills, experience, stack, seniority and domain. The same resume and posting produce the same number every time. The optional AI is advisory and never becomes the score.',
  },
  {
    question: 'Do I need an account?',
    answer:
      'The role library and score anatomy are open. Job search, the workspace, saved reports and the tracker need an account so the search decisions and reports have somewhere to live. The Free plan covers the evaluation workspace; paid plans add application automation.',
  },
  {
    question: 'What does the AI actually do?',
    answer:
      'It is an optional second opinion. It can suggest a clearer sentence from evidence already on the resume, and it is gated by measured keyword evidence. It is not required to score a role, and turning it off does not change the product score.',
  },
]

export default function About() {
  return (
    <div className="page about-page">
      <header className="about-hero">
        <div className="about-hero-copy">
          <p className="eyebrow">About us</p>
          <h1>A clear reading of open water.</h1>
          <p className="lede">
            Pelagic scores a resume against a specific job posting, then shows you the evidence behind
            every axis. It is built for the moment before you apply, when a little clarity is worth more
            than another tab.
          </p>
          <div className="hero-actions">
            <Link className="btn" to="/method">
              How the score is made
            </Link>
            <Link className="btn ghost" to="/anatomy">
              Open a specimen
            </Link>
          </div>
        </div>

        <aside className="about-card" aria-label="The premise">
          <span className="meta">Field note 00 / the premise</span>
          <p className="about-card-title">A score with a paper trail.</p>
          <div className="about-card-split">
            <div>
              <span className="about-card-label">This is</span>
              <p>A deterministic reading of one document against one posting.</p>
            </div>
            <div>
              <span className="about-card-label">This is not</span>
              <p>A promise, a ranking, or a rewrite that invents experience.</p>
            </div>
          </div>
          <p className="about-card-foot">
            <span>Same resume</span>
            <span>Same posting</span>
            <span>Same report</span>
          </p>
        </aside>
      </header>

      <section className="about-section about-why">
        <div className="about-why-copy">
          <p className="eyebrow">01 / Why this exists</p>
          <h2>Job search is a series of small guesses.</h2>
          <p className="lede">
            Most tools answer whether the document survived the parser. That is useful. It is not the
            same question as whether the work fits.
          </p>
          <p>
            A job seeker is asked to infer a lot from a posting: which words are must-haves, which are
            boilerplate, which parts of a career belong at the top of the page. The feedback arrives late,
            if it arrives at all.
          </p>
          <p>
            We wanted the opposite of a black box. A number that can be opened, a match that can be read,
            and a gap that is allowed to stay a gap. The point is not to make the decision for you. It is
            to give you something firmer to decide with.
          </p>
        </div>

        <aside className="about-quote">
          <blockquote>“A fit score should be something you can argue with.”</blockquote>
          <p className="meta">The whole design follows from that sentence.</p>
        </aside>
      </section>

      <section className="about-section" aria-labelledby="about-audience">
        <p className="eyebrow">02 / Who it is for</p>
        <h2 id="about-audience">Built for the person making the application.</h2>
        <div className="about-audience">
          {AUDIENCE.map((item) => (
            <article className="about-audience-card" key={item.label}>
              <p className="meta">{item.label}</p>
              <h3>{item.title}</h3>
              <p>{item.body}</p>
            </article>
          ))}
        </div>
      </section>

      <section className="about-section" aria-labelledby="about-beliefs">
        <p className="eyebrow">03 / What we believe</p>
        <h2 id="about-beliefs">Five rules we do not bend.</h2>
        <div className="about-principles">
          {PRINCIPLES.map((principle) => (
            <article className="about-principle" key={principle.number}>
              <span className="about-principle-number">{principle.number}</span>
              <div>
                <h3>{principle.title}</h3>
                <p>{principle.body}</p>
              </div>
              <p className="about-principle-note">{principle.note}</p>
            </article>
          ))}
        </div>
      </section>

      <section className="about-name" aria-labelledby="about-name-title">
        <div>
          <p className="eyebrow">04 / The name</p>
          <p className="about-word" id="about-name-title">
            pelagic
          </p>
          <p className="about-pronunciation">/pəˈlædʒɪk/ · adjective</p>
        </div>
        <div className="about-name-copy">
          <p className="about-definition">Relating to the open sea.</p>
          <p>
            The open sea is not empty. It is just not marked. A job search can feel like that: no lane
            lines, no scoreboard, and a lot of advice from the surface.
          </p>
          <p>
            We are not trying to make the water smaller. We are trying to give you a better instrument for
            reading it.
          </p>
        </div>
      </section>

      <section className="about-section" aria-labelledby="about-build">
        <p className="eyebrow">05 / How it is built</p>
        <h2 id="about-build">Small, visible, and deliberately boring.</h2>
        <div className="about-build">
          {BUILD.map((item) => (
            <article className="about-build-card" key={item.label}>
              <p className="meta">{item.label}</p>
              <h3>{item.title}</h3>
              <p>{item.body}</p>
            </article>
          ))}
        </div>
      </section>

      <section className="about-section" aria-labelledby="about-faq">
        <p className="eyebrow">06 / Questions</p>
        <h2 id="about-faq">The short answers.</h2>
        <div className="about-faq">
          {FAQ.map((item) => (
            <details className="about-faq-item" key={item.question}>
              <summary>{item.question}</summary>
              <p>{item.answer}</p>
            </details>
          ))}
        </div>
      </section>

      <section className="about-wont" aria-labelledby="about-wont">
        <p className="eyebrow">07 / The guardrails</p>
        <h2 id="about-wont">What we will not do.</h2>
        <ul className="about-wont-list">
          {WONT.map((item) => (
            <li key={item}>{item}</li>
          ))}
        </ul>
      </section>

      <section className="about-cta">
        <p className="eyebrow">Start with a real posting</p>
        <h2>Bring the role. Keep the resume honest.</h2>
        <p className="lede">
          The first score is free. The report will show you the evidence, the gaps and the next move. You
          decide whether the role is worth the application.
        </p>
        <div className="hero-actions">
          <Link className="btn" to="/evaluate">
            Open the workspace
          </Link>
          <Link className="btn ghost" to="/field-guide">
            Read the field guide
          </Link>
        </div>
      </section>
    </div>
  )
}
