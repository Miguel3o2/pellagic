import { JOBS, SAMPLE_RESUME } from '../data/jobs'
import { evaluateResume } from '../lib/evaluate'

const EXAMPLE_JOB = JOBS[0]

const WORKED = evaluateResume({
  resumeText: SAMPLE_RESUME,
  resumeName: 'priya-raman.txt',
  job: EXAMPLE_JOB,
})

const RAW_TOTAL = WORKED.axes.reduce((sum, axis) => sum + axis.score * axis.weight, 0)

const VERDICT_LABEL: Record<string, string> = {
  strong: 'Strong',
  good: 'Good',
  fair: 'Fair',
  weak: 'Weak',
}

const STAGES = [
  {
    name: 'Parse',
    body: 'The resume comes apart into sections, dates, titles and skill spans; the posting into must-haves and nice-to-haves. A layout the parser cannot read counts as a first-class failure, not a footnote.',
    input: 'Resume text or file, posting text',
    output: 'Sections, dates, titles, term spans',
  },
  {
    name: 'Compare',
    body: 'Only the terms the posting actually asks for are looked up on the resume, through a small ontology of aliases — so Postgres counts as SQL, and Docker does not become Kubernetes.',
    input: 'Term spans from both documents',
    output: 'Matched, partial and missing terms',
  },
  {
    name: 'Score',
    body: 'Five axes are computed, each with a fixed weight. The overall figure is their weighted sum, clamped at a floor and a ceiling so that no single axis can carry the result.',
    input: 'Term outcomes, tenure, seniority, domain',
    output: 'Five axis scores and one overall',
  },
  {
    name: 'Explain',
    body: 'Every axis ships with its rationale, and each requirement that can be quoted back is quoted back. Where no supporting line exists, the report says none was found instead of guessing.',
    input: 'Axis scores and evidence rows',
    output: 'A report you can argue with',
  },
]

const AXIS_NOTE: Record<string, string> = {
  skills: 'The problem skills the posting is really about, matched through the ontology',
  experience: 'Years mentioned, and whether the work described is production work',
  stack: 'Tools and platforms named on the resume, not implied by their cousins',
  seniority: 'The title rank on the resume measured against the rank the posting asks for',
  domain: 'Industry vocabulary, so a recruiter can map your work quickly',
}

export default function Method() {
  return (
    <div className="page">
      <div className="page-head">
        <p className="eyebrow">Method</p>
        <h1>Treat matching as retrieval, then as a decision you can audit.</h1>
        <p className="lede">
          The design prejudice is simple: do not hide a classifier behind a chat box. Publish the axes, the
          weights, and the things the system cannot see. Everything on this page is the same arithmetic the
          workspace runs — including the worked example below, which is computed live from the sample
          resume and the first role in the library.
        </p>
      </div>

      <section className="section" id="pipeline">
        <div className="section-head">
          <div>
            <p className="eyebrow">Pipeline</p>
            <h2>Four stages, each one inspectable</h2>
          </div>
          <p className="lede">
            A score that cannot be traced back to a line of text is a number without an argument. The
            stages below are the whole pipeline; nothing else happens in between.
          </p>
        </div>

        <div className="pipeline">
          {STAGES.map((stage, index) => (
            <article className="stage" key={stage.name}>
              <span className="num">{String(index + 1).padStart(2, '0')}</span>
              <h3 className="display">{stage.name}</h3>
              <p>{stage.body}</p>
              <dl className="io">
                <div>
                  <dt>In</dt>
                  <dd>{stage.input}</dd>
                </div>
                <div>
                  <dt>Out</dt>
                  <dd>{stage.output}</dd>
                </div>
              </dl>
            </article>
          ))}
        </div>
      </section>

      <section className="section" id="scoring">
        <div className="section-head">
          <div>
            <p className="eyebrow">Scoring</p>
            <h2>Five axes, one published blend</h2>
          </div>
          <p className="lede">
            The weights are fixed in this version and printed here so you can recompute the overall score
            from the parts. Nothing is learned from recruiter clicks behind your back.
          </p>
        </div>

        <div className="split">
          <div>
            <table className="weights">
              <thead>
                <tr>
                  <th>Axis</th>
                  <th>Weight</th>
                  <th>On this pair</th>
                </tr>
              </thead>
              <tbody>
                {WORKED.axes.map((axis) => (
                  <tr key={axis.key}>
                    <td>
                      <strong>{axis.label}</strong>
                      <br />
                      <span className="muted small">{AXIS_NOTE[axis.key]}</span>
                    </td>
                    <td>{Math.round(axis.weight * 100)}%</td>
                    <td>{axis.score}</td>
                  </tr>
                ))}
              </tbody>
            </table>
            <p className="meta" style={{ marginTop: '0.9rem' }}>
              The last column is the sample resume scored against {EXAMPLE_JOB.company} — the same numbers
              used in the worked example.
            </p>
          </div>

          <div className="stack">
            <section className="card">
              <p className="meta mb-1">How the blend is written</p>
              <p className="mono-block">
                overall = clamp(Σ axis.score × axis.weight, 32, 96)
              </p>
              <p className="small">
                Clamping keeps a perfect parse from reading as certainty and a rough one from reading as
                zero. It is a bound on presentation, not a bonus.
              </p>
            </section>

            <section className="card">
              <p className="meta mb-1">Fit bands</p>
              <ul className="note-list">
                <li>
                  <strong>Strong</strong> — 82 and above. Recoverable as written.
                </li>
                <li>
                  <strong>Good</strong> — 70 to 81. Worth applying after a light edit.
                </li>
                <li>
                  <strong>Fair</strong> — 58 to 69. A stretch, or a translation problem.
                </li>
                <li>
                  <strong>Weak</strong> — below 58. The document does not reach the posting.
                </li>
              </ul>
            </section>

            <section className="card">
              <p className="meta mb-1">Confidence is not fit</p>
              <p className="small">
                It tracks how completely the document could be read — word count, whether the posting
                yielded enough required terms. A confident low score means the answer is reliable, not
                that the answer is kind.
              </p>
            </section>
          </div>
        </div>
      </section>

      <section className="section alt" id="worked-example">
        <div className="section-head">
          <div>
            <p className="eyebrow">Worked example</p>
            <h2>{EXAMPLE_JOB.company} · {EXAMPLE_JOB.title}</h2>
          </div>
          <p className="lede">
            Computed in the page you are reading, from the sample resume in the role library. No number
            below is typed in by hand.
          </p>
        </div>

        <table className="table worked">
          <thead>
            <tr>
              <th>Axis</th>
              <th>Score</th>
              <th>Weight</th>
              <th>Contribution</th>
            </tr>
          </thead>
          <tbody>
            {WORKED.axes.map((axis) => (
              <tr key={axis.key}>
                <th scope="row">{axis.label}</th>
                <td className="num">{axis.score}</td>
                <td className="num">{Math.round(axis.weight * 100)}%</td>
                <td className="num">{(axis.score * axis.weight).toFixed(1)}</td>
              </tr>
            ))}
            <tr className="total">
              <th scope="row">Overall</th>
              <td className="num">—</td>
              <td className="num">100%</td>
              <td className="num">{WORKED.overall}</td>
            </tr>
          </tbody>
        </table>

        <p className="meta" style={{ marginTop: '1rem' }}>
          Weighted sum {RAW_TOTAL.toFixed(1)}, rounded and clamped to the 32–96 range → reported{' '}
          {WORKED.overall}. Verdict {VERDICT_LABEL[WORKED.verdict]}, confidence {WORKED.confidence}. The
          whole report — evidence quotes, gaps and next actions — is one click away in the workspace.
        </p>
      </section>

      <section className="section" id="guardrails">
        <div className="section-head">
          <div>
            <p className="eyebrow">Guardrails</p>
            <h2>What we will not do</h2>
          </div>
          <p className="lede">
            These are product constraints, not aspirations. Each one is cheaper to break than to keep,
            which is exactly why they are written down.
          </p>
        </div>

        <div className="grid-2">
          <article className="card">
            <h3>Invent skills to raise the score</h3>
            <p>
              If the posting wants Kubernetes and the resume never says so, Kubernetes is reported as a
              gap. The editor cannot add a term that is absent from the text, by construction.
            </p>
          </article>
          <article className="card">
            <h3>Hide the weights behind “proprietary AI”</h3>
            <p>
              The axes, their weights and the arithmetic are on this page. A scoring system you are not
              allowed to inspect is a scoring system you cannot argue with.
            </p>
          </article>
          <article className="card">
            <h3>Call a chat completion a match model</h3>
            <p>
              Scoring is deterministic and repeatable: the same resume and the same posting produce the
              same report, which is what makes the number comparable at all.
            </p>
          </article>
          <article className="card">
            <h3>Learn from “who got the interview”</h3>
            <p>
              Training on outcomes without a selection-bias story teaches the model the hiring bias of the
              past. We would rather publish a plain model we can defend.
            </p>
          </article>
        </div>
      </section>

      <section className="section" id="limits">
        <div className="section-head">
          <div>
            <p className="eyebrow">Limits</p>
            <h2>Where this breaks</h2>
          </div>
        </div>

        <div className="panel">
          <ul className="note-list">
            <li>
              <strong>It reads the document, not the person.</strong> Work that is real but unwritten is
              invisible, and no score can recover it.
            </li>
            <li>
              <strong>It cannot see a referral, a portfolio or a conversation.</strong> Those are what
              usually decide an application; this number only decides whether the application is worth
              sending as written.
            </li>
            <li>
              <strong>Confidence falls when the file is hard to read.</strong> Multi-column layouts and
              graphics confuse parsers — which is a real problem for humans reading the same file, too.
            </li>
            <li>
              <strong>Tenure is a proxy.</strong> Years of experience say little about the systems someone
              has actually shipped, and the model treats them as exactly that: a proxy.
            </li>
          </ul>
        </div>
      </section>
    </div>
  )
}
