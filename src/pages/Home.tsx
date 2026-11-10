import { Link } from 'react-router-dom'
import { JOBS, SAMPLE_RESUME } from '../data/jobs'
import { evaluateResume } from '../lib/evaluate'
import { readUser } from '../lib/session'

const VERDICT_LABEL: Record<string, string> = {
  strong: 'Strong match',
  good: 'Good match',
  fair: 'Fair match',
  weak: 'Weak match',
}

const SAMPLE = evaluateResume({ resumeText: SAMPLE_RESUME, resumeName: 'priya-raman.txt', job: JOBS[0] })
const FEATURED = JOBS.map((job) => ({
  job,
  report: evaluateResume({ resumeText: SAMPLE_RESUME, resumeName: 'priya-raman.txt', job }),
}))

export default function Home() {
  const user = readUser()

  return (
    <>
      <section className="hero">
        <div className="hero-panel">
          <div className="hero-copy">
            <p className="eyebrow">Resume × job posting</p>
            <h1>Know the fit before you apply.</h1>
            <p className="lede">
              Pelagic scores a real resume against a real posting — skills, stack, tenure, seniority and
              domain — then shows the sentence each verdict came from. Not a mystery percentage, and not a
              rewriter that invents experience.
            </p>
            <div className="hero-actions">
              <Link className="btn" to="/jobs">
                Search jobs
              </Link>
              <Link className="btn ghost" to="/evaluate">
                Evaluate a role
              </Link>
              <Link className="btn quiet" to="/method">
                How scoring works
              </Link>
            </div>
            <p className="hero-note">
              {user
                ? 'Search live postings and keep your pipeline in one place.'
                : 'Sign in to search jobs, score a posting, and keep your tracker.'}{' '}
              Bring a .pdf, .docx, .md or plain-text resume.
            </p>
            <div className="hero-sources" aria-label="Public applicant tracking systems used by sourcing">
              <span>Public ATS feeds</span>
              <span>Greenhouse</span>
              <span>Lever</span>
              <span>Ashby</span>
            </div>
          </div>

          <div className="hero-visual">
            <div className="fit-card">
              <div className="fit-card-head">
                <div className="fit-card-ident">
                  <span className="meta">Sample report</span>
                  <span className="fit-role">
                    {SAMPLE.job.company} — {SAMPLE.job.title}
                  </span>
                </div>
                <span className="verdict-tag">{VERDICT_LABEL[SAMPLE.verdict]}</span>
              </div>
              <div className="fit-card-body">
                <div className="fit-score">
                  <b>{SAMPLE.overall}</b>
                  <span className="meta">/ 100 overall fit · confidence {SAMPLE.confidence}</span>
                </div>
                <div className="axis-mini">
                  {SAMPLE.axes.map((axis) => (
                    <div key={axis.key}>
                      <label>
                        <span>{axis.label}</span>
                        <span className="n">{axis.score}</span>
                      </label>
                      <div className="bar">
                        <i style={{ width: `${axis.score}%` }} />
                      </div>
                    </div>
                  ))}
                </div>
              </div>
              <p className="fit-card-note">
                The same evidence, gaps and next actions are in the full report.
              </p>
            </div>
          </div>
        </div>
      </section>

      <section className="section">
        <div className="section-head centered">
          <div>
            <p className="eyebrow">Method</p>
            <h2>Three steps, every one of them inspectable</h2>
          </div>
          <p className="lede">
            Screens are lexical first and about scope second. Pelagic keeps those layers separate instead
            of blending them into one vanity score.
          </p>
        </div>

        <div className="points">
          <div className="point">
            <span className="num">01</span>
            <h3>Parse</h3>
            <p>
              Resume into sections, dates, titles and skill spans; posting into must-haves and
              nice-to-haves. A layout the parser cannot read is a first-class failure, not a footnote.
            </p>
          </div>
          <div className="point">
            <span className="num">02</span>
            <h3>Score</h3>
            <p>
              Five weighted axes — skills, experience, stack, seniority, domain — matched through a small
              ontology of aliases, so “Kubernetes” is not inferred from “Docker”.
            </p>
          </div>
          <div className="point">
            <span className="num">03</span>
            <h3>Explain</h3>
            <p>
              Each axis ships with its rationale and the line of the resume it rests on. Where there is no
              supporting line, the result says so. Missing stays missing.
            </p>
          </div>
        </div>
      </section>

      <section className="section">
        <div className="section-head">
          <div>
            <p className="eyebrow">Field notes</p>
            <h2>Don’t just read the number. Read the specimen.</h2>
          </div>
          <p className="lede">
            Two new ways into the same arithmetic: a live report opened up piece by piece, and a short
            field guide for the moment before you send.
          </p>
        </div>

        <div className="guide-teasers">
          <Link className="guide-teaser" to="/anatomy">
            <span className="guide-teaser-kicker">Score anatomy · specimen 01</span>
            <span className="guide-teaser-title">
              {FEATURED[0].job.company} — {FEATURED[0].job.title}
            </span>
            <span className="guide-teaser-score">
              <b>{FEATURED[0].report.overall}</b>
              <span className="meta">overall fit · confidence {FEATURED[0].report.confidence}</span>
            </span>
            <span className="guide-teaser-foot">
              Open the axes, the evidence and the gaps <span aria-hidden="true">→</span>
            </span>
          </Link>

          <Link className="guide-teaser guide-teaser-alt" to="/field-guide">
            <span className="guide-teaser-kicker">Field guide · edition 01</span>
            <span className="guide-teaser-title">How to read a fit score without letting it read you.</span>
            <span className="guide-teaser-note">
              Six pre-flight checks, three questions, and the bands translated into decisions.
            </span>
            <span className="guide-teaser-foot">
              Read the field guide <span aria-hidden="true">→</span>
            </span>
          </Link>
        </div>
      </section>

      <section className="section">
        <div className="section-head">
          <div>
            <p className="eyebrow">Demo corpus</p>
            <h2>One resume, six postings</h2>
          </div>
          <Link className="btn ghost" to="/role-library">
            All roles
          </Link>
        </div>

        <div className="role-list">
          {FEATURED.map(({ job, report }) => (
            <Link className="role" to={`/evaluate?job=${job.id}`} key={job.id}>
              <div>
                <p className="meta">
                  {job.company} · {job.location}
                </p>
                <h3>{job.title}</h3>
                <div className="role-meta">
                  <span className="tag">{job.seniority}</span>
                  <span className="tag">{job.domain}</span>
                  <span className="tag">{job.salary}</span>
                </div>
              </div>
              <div className="score-col">
                <div className={`score ${report.verdict}`}>{report.overall}</div>
                <span className="btn ghost sm">Open</span>
              </div>
            </Link>
          ))}
        </div>

        <p className="hero-note">
          Every posting is scored against the same sample resume, so the numbers are directly comparable —
          open one to see which axis gave way.
        </p>
      </section>

      <section className="section soft">
        <div className="section-head centered">
          <div>
            <p className="eyebrow">Boundaries</p>
            <h2>What the score refuses to do</h2>
          </div>
          <p className="lede">
            The honest limits are part of the product. An evaluation you cannot argue with is not worth
            much.
          </p>
        </div>

        <div className="grid-2">
          <article className="card">
            <h3>Invent experience</h3>
            <p>
              No fabricated skills, roles or dates to lift a number. If the posting wants Kubernetes and
              the resume never says so, it is reported as a gap — never inserted.
            </p>
          </article>
          <article className="card">
            <h3>Hide the weights</h3>
            <p>
              The five axes and their weights are published, not tucked behind “proprietary AI”. You can
              recompute the overall score from the parts.
            </p>
          </article>
          <article className="card">
            <h3>Sell a chatbot as a match model</h3>
            <p>
              A chat completion is not a ranking system. Scoring is deterministic and repeatable: the same
              resume and posting give the same result.
            </p>
          </article>
          <article className="card">
            <h3>Claim certainty</h3>
            <p>
              Confidence tracks how completely the document could be read — not how good the candidate is.
              The report says what it cannot see.
            </p>
          </article>
        </div>
      </section>

      <section className="section cta">
        <div className="cta-panel">
          <p className="eyebrow">Start</p>
          <h2>Search jobs, then score the one worth your time.</h2>
          <p className="lede">
            Search live public postings or paste your own description. Keep your resume; you will get a
            report you can defend in a screen, and a tracker that remembers where every role stands.
          </p>
          <div className="hero-actions">
            <Link className="btn" to="/jobs">
              Search jobs
            </Link>
            <Link className="btn ghost" to="/evaluate">
              Open the workspace
            </Link>
            <Link className="btn quiet" to="/role-library">
              Browse the role library
            </Link>
          </div>
        </div>
      </section>
    </>
  )
}
