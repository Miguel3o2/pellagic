import { useState } from 'react'
import { Link } from 'react-router-dom'
import { JOBS, SAMPLE_RESUME } from '../data/jobs'
import { evaluateResume } from '../lib/evaluate'

const SAMPLE = evaluateResume({
  resumeText: SAMPLE_RESUME,
  resumeName: 'priya-raman.txt',
  job: JOBS[0],
})

const SAMPLE_GAPS = SAMPLE.keywords
  .filter((keyword) => keyword.status !== 'matched')
  .slice(0, 3)
  .map((keyword) => keyword.term)

const CHECKLIST = [
  {
    id: 'evidence',
    label: 'I can point to the line that proves each must-have.',
    hint: 'If the proof is only in my head, the reviewer cannot see it either.',
  },
  {
    id: 'honest',
    label: 'I have not added a skill I cannot defend in a screen.',
    hint: 'A bracketed addition is a prompt to tell the truth, not a permission slip.',
  },
  {
    id: 'open',
    label: 'The posting is still open, and the location is real.',
    hint: 'A good score on a closed role is a very precise waste of an evening.',
  },
  {
    id: 'gap',
    label: 'I know which gap I am willing to leave as a gap.',
    hint: 'Not every missing term is worth a rewrite. Some are the reason to skip the role.',
  },
  {
    id: 'why',
    label: 'I have a sentence ready for why this company, not just this role.',
    hint: 'The score measures the document. The sentence is the part only you can bring.',
  },
  {
    id: 'lower',
    label: 'I would still apply if the score were ten points lower.',
    hint: 'If the answer is no, the number is doing the deciding for you.',
  },
]

const QUESTIONS = [
  {
    number: '01',
    title: 'Which axis is doing the work?',
    body: 'A 78 can be a strong skills story with a weak domain match, or a comfortable title with almost none of the stack. Open the axes before you trust the blend.',
    margin: 'The overall is a summary. The axis is the decision.',
  },
  {
    number: '02',
    title: 'Is the missing term a must-have or a nice-to-have?',
    body: 'A missing nice-to-have is a note. A missing must-have is a different application, or a different role. The posting tells you which one you are looking at.',
    margin: 'Read the requirement before you read the score.',
  },
  {
    number: '03',
    title: 'What changed between versions?',
    body: 'The editor can move real work forward and canonicalise a term you already used. It cannot turn an absent skill into evidence. If the number moved, ask which sentence moved it.',
    margin: 'A score that cannot explain its movement is not a version history.',
  },
]

const BANDS = [
  {
    verdict: 'strong',
    label: 'Strong',
    range: '82–100',
    read: 'The document already reaches the posting.',
    move: 'Apply. Spend the saved time on the first thirty seconds of the screen.',
  },
  {
    verdict: 'good',
    label: 'Good',
    range: '70–81',
    read: 'The shape is right; one or two pieces are thin.',
    move: 'Make the smallest honest edit that surfaces real work. Then send it.',
  },
  {
    verdict: 'fair',
    label: 'Fair',
    range: '58–69',
    read: 'A stretch, or a translation problem.',
    move: 'Find the missing must-have. If it is not in the resume, do not invent it.',
  },
  {
    verdict: 'weak',
    label: 'Weak',
    range: 'Below 58',
    read: 'The document does not reach the posting as written.',
    move: 'Skip it, or change the target. A rewrite cannot manufacture evidence.',
  },
]

const LIMITS = [
  {
    title: 'It reads the document, not the person.',
    body: 'Real work that is unwritten is invisible. A referral, a portfolio or a conversation can outweigh every axis on this page.',
  },
  {
    title: 'It cannot see the market.',
    body: 'A role can be a strong fit and still be frozen, already filled, or paying below your floor. The score does not know.',
  },
  {
    title: 'Confidence is not fit.',
    body: 'Confidence tracks how completely the file could be read. A confident low score is a reliable answer, not a kind one.',
  },
  {
    title: 'The model is deliberately small.',
    body: 'It knows a defined set of terms and aliases. If your work uses a vocabulary it does not carry, the gap may be the dictionary, not you.',
  },
]

export default function FieldGuide() {
  const [checked, setChecked] = useState<string[]>([])

  function toggle(id: string) {
    setChecked((current) =>
      current.includes(id) ? current.filter((item) => item !== id) : [...current, id]
    )
  }

  return (
    <div className="page field-guide-page">
      <header className="guide-hero">
        <div className="guide-hero-copy">
          <p className="eyebrow">Field guide / edition 01</p>
          <h1>How to read a fit score without letting it read you.</h1>
          <p className="lede">
            A short, opinionated manual for the moment between “this looks interesting” and “send it.” No
            growth hacks. No certainty. Just the checks that make a number useful.
          </p>
          <div className="hero-actions">
            <Link className="btn" to="/anatomy">
              Open a specimen
            </Link>
            <Link className="btn ghost" to="/evaluate">
              Score your own
            </Link>
          </div>
        </div>

        <aside className="guide-cover" aria-label="Field guide contents">
          <span className="meta">Pelagic / field notes</span>
          <div className="guide-cover-mark">FG</div>
          <p className="guide-cover-title">The application is the experiment. The score is one reading.</p>
          <ol>
            <li>
              <a href="#preflight">Pre-flight</a>
            </li>
            <li>
              <a href="#questions">Three questions</a>
            </li>
            <li>
              <a href="#bands">The bands, translated</a>
            </li>
            <li>
              <a href="#gap">A gap is information</a>
            </li>
            <li>
              <a href="#limits">Where this breaks</a>
            </li>
          </ol>
        </aside>
      </header>

      <div className="guide-layout">
        <aside className="guide-index" aria-label="Guide sections">
          <p className="meta">Contents</p>
          <a href="#preflight">01 / Pre-flight</a>
          <a href="#questions">02 / Three questions</a>
          <a href="#bands">03 / The bands</a>
          <a href="#gap">04 / The gap</a>
          <a href="#limits">05 / Limits</a>
        </aside>

        <div className="guide-content">
          <section className="guide-section" id="preflight">
            <p className="eyebrow">01 / Pre-flight</p>
            <h2>Six checks before you send.</h2>
            <p className="lede">
              The score is a reading of the document. These are the questions the document cannot answer.
              Tick them honestly; the page will not send anything for you.
            </p>

            <div className="preflight">
              <div className="preflight-head">
                <p className="meta">Pre-flight checklist</p>
                <p className="preflight-count">
                  <b>{checked.length}</b> / {CHECKLIST.length}
                </p>
              </div>
              <div className="preflight-meter" aria-hidden="true">
                <i style={{ width: `${(checked.length / CHECKLIST.length) * 100}%` }} />
              </div>
              <div className="preflight-list">
                {CHECKLIST.map((item, index) => {
                  const isChecked = checked.includes(item.id)
                  return (
                    <label className={`preflight-item${isChecked ? ' is-checked' : ''}`} key={item.id}>
                      <input
                        type="checkbox"
                        checked={isChecked}
                        onChange={() => toggle(item.id)}
                      />
                      <span className="preflight-box" aria-hidden="true">
                        {isChecked ? '✓' : String(index + 1).padStart(2, '0')}
                      </span>
                      <span className="preflight-copy">
                        <span>{item.label}</span>
                        <small>{item.hint}</small>
                      </span>
                    </label>
                  )
                })}
              </div>
            </div>
          </section>

          <section className="guide-section" id="questions">
            <p className="eyebrow">02 / Three questions</p>
            <h2>Ask the score what it means.</h2>
            <p className="lede">
              A number without a follow-up is a horoscope. These three questions turn it back into a
              decision.
            </p>

            <div className="guide-questions">
              {QUESTIONS.map((question) => (
                <article className="guide-question" key={question.number}>
                  <span className="guide-question-number">{question.number}</span>
                  <div>
                    <h3>{question.title}</h3>
                    <p>{question.body}</p>
                    <p className="guide-margin">{question.margin}</p>
                  </div>
                </article>
              ))}
            </div>
          </section>

          <section className="guide-section" id="bands">
            <p className="eyebrow">03 / The bands</p>
            <h2>What the number is allowed to mean.</h2>
            <p className="lede">
              The bands are deliberately plain. They describe how far the document reaches, not how far
              your career should go.
            </p>

            <div className="guide-bands">
              {BANDS.map((band) => (
                <article className={`guide-band ${band.verdict}`} key={band.verdict}>
                  <div className="guide-band-head">
                    <span className={`score ${band.verdict}`}>{band.label}</span>
                    <span className="meta">{band.range}</span>
                  </div>
                  <p className="guide-band-read">{band.read}</p>
                  <p className="small">{band.move}</p>
                </article>
              ))}
            </div>
          </section>

          <section className="guide-section guide-gap" id="gap">
            <p className="eyebrow">04 / The gap</p>
            <blockquote className="guide-pullquote">
              A gap is not a homework assignment. It is information.
            </blockquote>
            <div className="guide-gap-copy">
              <p>
                The useful thing about a missing term is not that you can add it. It is that you can decide
                whether the role still makes sense without it. If the posting says Kubernetes and the
                resume never does, the honest move is to find the Kubernetes story or find another role.
              </p>
              <p>
                The editor can re-order your own bullets and canonicalise a term you already used. It
                cannot manufacture the experience behind it. That constraint is the product.
              </p>
            </div>
            <div className="guide-live-note">
              <p className="meta">Live from the first specimen</p>
              <p>
                {SAMPLE.job.company} · {SAMPLE.job.title} scores <b>{SAMPLE.overall}</b> for the sample
                resume, and still leaves{' '}
                {SAMPLE_GAPS.length ? SAMPLE_GAPS.join(', ') : 'nothing'} on the gap list. The number did
                not fill them in.
              </p>
            </div>
          </section>

          <section className="guide-section" id="limits">
            <p className="eyebrow">05 / Limits</p>
            <h2>Where this breaks.</h2>
            <div className="guide-limits">
              {LIMITS.map((limit) => (
                <article key={limit.title}>
                  <h3>{limit.title}</h3>
                  <p>{limit.body}</p>
                </article>
              ))}
            </div>
          </section>

          <section className="guide-cta">
            <p className="eyebrow">Next</p>
            <h2>Bring a real posting. Keep your real resume.</h2>
            <p className="lede">
              The first score is free. The report will show you the evidence, the gaps and the next move.
              You decide whether the role is worth the application.
            </p>
            <div className="hero-actions">
              <Link className="btn" to="/evaluate">
                Open the workspace
              </Link>
              <Link className="btn ghost" to="/anatomy">
                See a full specimen
              </Link>
            </div>
          </section>
        </div>
      </div>
    </div>
  )
}
