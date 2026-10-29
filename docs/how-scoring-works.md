# How scoring works

The method is also described in the product at `/method`, with a worked example
computed live on the page. This page is the same thing in longer form.

## Treat the posting as a query

A run happens in four stages: **parse** both documents, **compare** them as a
retrieval problem, **score** across five axes, and **explain** every number.

Each stage is inspectable on the report. That is the whole point: a score you
cannot audit is just an opinion with a decimal point.

## The five axes

| Axis | Weight | What it measures |
| --- | --- | --- |
| Skills overlap | 35% | Whether the problem-defining skills in the posting are evidenced in the resume |
| Experience depth | 25% | Years the resume signals, against years the posting asks for |
| Tooling / stack | 20% | The concrete tools and platforms named |
| Seniority fit | 10% | The resume's title trajectory against the level of the posting |
| Domain / industry | 10% | Industry vocabulary that lets a reader place you quickly |

The blend is fixed and published. There are no hidden inputs, no recruiter
black box, and no secret ingredient.

## How each axis is built

- **Skills overlap and tooling** come from one comparison split in two by kind.
  Each term the posting asks for is looked for under its own name and under known
  aliases — `k8s` counts for Kubernetes, `sklearn` for scikit-learn, `torch` for
  PyTorch. A close relative in the same family, such as TensorFlow where the
  posting asks for PyTorch, counts as partial credit rather than absent.
- **Experience depth** reads stated years from both documents and rewards a
  resume that meets or exceeds what the posting asks for, with a bonus for the
  word *production*. Tenure is a proxy, not proof.
- **Seniority fit** compares the level implied by your titles against the
  posting's level. Sitting above the posting is a mild positive; sitting below it
  is not fatal, because scope of ownership matters more than a title.
- **Domain** looks for the industry's vocabulary — the words a recruiter skims
  for when deciding whether you are a quick map.

## Fit bands

| Verdict | Score |
| --- | --- |
| Strong match | 82+ |
| Good match | 70–81 |
| Fair match | 58–69 |
| Weak match | below 58 |

Scores are bounded between **32 and 96**. A perfect 100 would be a claim no text
comparison can honestly support, and a 0 would be equally dishonest — every axis
has a floor beneath which the model will not pretend to certainty it does not
have.

## Why "Confidence" exists

A resume that is four lines long, or a posting with no recognisable requirements,
produces a number the tool cannot stand behind. Confidence moves with the amount
of usable material, from 40 upward, and it is printed next to the score for that
reason.

Read a confident 62 and a shaky 78 differently. The first is a real gap. The
second may simply be a thin document.

## The guardrails

- **No invented experience.** Missing terms are reported as missing. The editor
  is explicitly forbidden from inserting a skill it cannot find in your text.
- **No keyword stuffing.** The advice is always "name it next to the system it
  served, *if it is true* — otherwise leave it off".
- **Aliases, not mind-reading.** The model knows `torch` means PyTorch. It does
  not silently read "built recommendation systems" as ranking experience unless
  the words are actually there.

## Where this breaks

Being straight about the limits is part of the design:

- **It is lexical.** A skill you describe without naming may score as absent. If
  the resume says "built a two-stage recommender" but never the word *retrieval*,
  expect a gap. The fix is to be more specific about work you really did — not to
  invent anything.
- **It sees only two documents.** It cannot credit work you did not write down,
  and it cannot see the rest of the process: the referral, the timing, the team
  fit, the interview.
- **It is not a hiring decision.** A 90 means the document is a strong retrieval
  match for that posting. It says nothing about whether you will get the job.
- **Postings vary.** A vague posting produces a vague report, because there is
  less to match against.
- **The optional second opinion is not the score.** A deployment may show an
  experimental model signal beside the report. It never changes the deterministic
  overall fit or verdict; if it is absent, nothing is missing from the score.

## The browser and the server agree

Home, the role library and the method page score a bundled sample resume in your
browser so those pages render instantly. The workspace posts to the server. Both
use the same model — deliberately, down to the rounding — so the same resume and
the same posting give the same number whichever side computes it.

## One caveat about the role library

The library's fit figures are computed for the **bundled sample resume**, not
yours. They exist to show the model working across six different postings. Your
own numbers come from the workspace.
