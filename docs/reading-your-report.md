# Reading your report

The report opens after an evaluation and lives at `/report`. Treat it as a
working document, not a certificate: every number on it should be checkable
against your own resume.

If you open `/report` without having run anything, you get **No report yet** and
a link back to the workspace.

## The header

The company and posting title you measured against, when the run happened, and
which resume file it used.

## Verdict, overall fit, and confidence

- **Overall fit** is a score out of 100, blended from the five axes below.
- **Verdict** names the band that score falls into:

  | Verdict | Score |
  | --- | --- |
  | Strong match | 82 and above |
  | Good match | 70–81 |
  | Fair match | 58–69 |
  | Weak match | below 58 |

- **Confidence** is how much the tool trusts its own reading, from 40 to 92. It
  rises with a substantial resume and with a posting rich in recognisable terms.
  A high score at low confidence means "this looks like a match, but there was
  thin material to work with" — worth a second look rather than a celebration.

Beneath those, five **axis bars** show the ingredients, each labelled with its
weight: skills overlap carries 35%, experience depth 25%, tooling/stack 20%, and
seniority fit and domain 10% each.
[How scoring works](how-scoring-works.md) explains what each one measures.

## Axis notes

A sentence or two per axis, explaining the specific number on *this* run rather
than offering generic advice. If the note says the stack is thin, it is because
the term overlap for tooling was genuinely low.

## Model second opinion (when enabled)

Some deployments run an optional experimental model alongside the deterministic
scorer. When it is enabled, the report may show **Model second opinion ·
experimental** with a second score and band. It is advisory only: **Overall fit**
and **Verdict** above still come from the deterministic scorer and do not change
because of it. The model was trained on synthetic examples, so treat its number
as a prompt to look closer, not as a second verdict. If the service is off or
unavailable, the panel is simply absent.

## Keyword coverage

Every term the posting actually asks for, with one of three states:

- **matched** — the term, or one of its known aliases, appears in your resume.
- **partial** — a close relative appears. If the posting asks for PyTorch and the
  resume says TensorFlow, you get partial credit rather than nothing, because the
  skill transfers even though the word differs.
- **missing** — nothing related appears. These are your gaps, and the report will
  not paper over them.

Only terms the posting itself contains are listed, so a short list means the
posting is broad rather than that the report is empty.

## Evidence against the posting

Up to six requirements lifted straight out of the posting, each paired with the
line from your resume that best supports it. Where there is no support, it says
**No supporting line recovered**.

This is the section to read first when a score disappoints. A requirement with no
recovered line is usually a real hole in the document: the work may exist, but the
resume never states it in words a reader can match.

## ATS parse

Five structural checks, each reported as a **Pass** or a **Flag** with a one-line
reason:

- a plain-text email a parser can route
- standard, canonical section headings
- dated history
- bulleted, line-level achievements
- no multi-column or placeholder wreckage

These are the failure modes that get a resume discarded before a person ever sees
it, independently of how good the content is.

## Defensible next edits

Two or three changes, marked **High** or **Med** impact. Each one is written to be
something you could defend in an interview — name the tools you actually used,
quantify the on-call contract, translate your domain language. Where the honest
answer is *leave it off*, that is what it says.

## How to read this

The report's own caveats, kept on the page deliberately. The short version: a high
score means the document is recoverable against this posting. It is not a hiring
recommendation, and it cannot see work you have not described.

## Acting on it

**Auto-edit this resume** takes you back to the workspace with the same posting
selected. **Score another** starts a fresh evaluation.

If you want to keep any of this, choose **Save to tracker** in the score panel:
the role, the posting and this report go into your account. An unsaved report is
a session view and goes when the tab does — see
[Your account and data](account-and-data.md#where-your-reports-live).

Two more sections sit under the report itself. **Cover letter** drafts a letter
built only from lines your resume already contains, and lists what it deliberately
did not claim. **Interview prep** turns the posting's requirement lines into the
questions to be ready for, marking each one covered or open. Both are covered in
[Cover letters and interviews](cover-letters-and-interviews.md).
