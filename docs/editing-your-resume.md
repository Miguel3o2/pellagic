# Editing your resume

Pelagic offers two editors, and they are held to one rule between them: **nothing
reaches your resume as a fact unless you can stand behind it.**

The automatic editor keeps that rule by never adding anything. The opt-in AI
editor is allowed to add, and keeps the rule by marking every word it adds — so
where the two disagree, you can see exactly where.

## Auto-edit to match

Always available. Choose **Auto-edit to match** in the workspace and a result
panel appears with the revised resume.

It does two things:

1. **Aligns your wording to the posting.** Where you used a general phrase and
   the posting uses a specific one, it moves towards the posting's vocabulary.
2. **Repairs ATS structure** — headings, dated history, bullets, a plain-text
   email — so the document survives a parser.

It is **deterministic**: the same resume and the same posting always produce the
same output. Nothing is sent to a language model, and there is no per-run
variation to worry about.

It does **not** add experience. If a skill is missing, it stays missing and stays
on your gap list.

## AI edit and Suggestions

These are **opt-in, and only available when the operator has configured a model
provider** for the deployment. When none is configured, the buttons are disabled
and the page says so, rather than failing quietly or pretending.

- **AI edit** asks a model to add the missing skills to your resume.
- **Suggestions** returns proposed changes for you to consider, rather than an
  applied rewrite.

When they are on, one convention decides everything else: **the model may add,
and it may not rewrite.** It is asked to hand back your resume exactly as it was
and to write its additions inside `[square brackets]`. Two things then happen to
that draft before you see it:

1. **Markdown is stripped.** Models like to answer with `**bold**`, `###` headings
   and horizontal rules. Your resume is plain text, so those are removed.
2. **The draft is checked, not trusted.** Every bracketed span is set aside — that
   is the part the model is allowed to have written. What is left has to be made
   of words your resume already used, and none of them may go missing. A draft
   that quietly reworded your resume, or added something outside the brackets, is
   **discarded**.

When a draft is discarded, the panel does not pretend. It is retitled
**Automatic edit (AI draft discarded)**, explains what the model did wrong, and
shows you the deterministic editor's work instead. You lose a draft, never a
truthful resume.

What is left is still a proposal, not a fact. **Review every bracketed insertion
and delete the ones that are not true.** A bracketed claim you cannot defend in
an interview is worse than an honest gap. The tool marks what it added; only you
know whether it happened.

Missing skills stay on your gap list either way. The listing never edits itself
just because the model found a sentence to hang a skill on.

## What the panel labels mean

The AI panel separates a term it can support from a term it cannot:

| Label | What it means | Effect on the score |
| --- | --- | --- |
| **High-Impact Addition** | The corpus has enough matched and missing examples, and a measured lift above the threshold | Shows the historical lift; the score moves only after you apply the edit and evaluate again |
| **Experimental Suggestion (Unvalidated)** | Not enough evidence yet, but your resume already shows adjacent evidence for the term | None. The suggestion is advisory and the score is unchanged |
| **Hidden** | No adjacent evidence, or enough samples without a measured lift | The term is not suggested at all |

"Experimental" does not mean the skill is probably right. It means the evidence
is not there yet, so the panel shows the term and leaves the decision to you. A
term with no adjacent evidence is never sent to the model, because there is
nothing in your resume to attach it to.

## Recording your decision (optional)

When the deployment has consented corpus storage switched on, the AI panel also
offers **Record my decisions about these suggestions.** It is off unless you tick
it, it applies only to that edit, and the box resets when the panel closes.

Ticking it records what you did with each verified or experimental term:
accepted the draft, changed it before using it, or discarded it. The record
holds the keyword, its tier, the sample size and observed lift the panel showed,
the matched and missing counts, and the posting's title, company, domain and
seniority. It does not hold the resume text or the job description.

That record is feedback about the suggestions, not proof that a term improves
your score. It is kept in its own stream, never read by the score-lift gate, and
deleted with your account. Leaving the box unticked changes nothing about the
edit or the report.

## Reviewing the result

Nothing is applied silently:

- **Apply edited resume** accepts the result into the workspace.
- **Discard** throws it away.
- **Use edited version** appears where the panel offers a comparison.

Nothing is written to your account. The edited text lives in the current browser
session, exactly like the report — see
[Your account and data](account-and-data.md#where-your-reports-live).

## Exporting the result

**Export PDF** and **Export DOCX** build a clean, one-column file from whatever
is currently in the workspace. Export after applying an edit and you get the
edited document.

## A word on keyword stuffing

If a posting asks for six things you have never used, the correct edit is to add
nothing. The report will keep listing those as gaps, and that is the honest
outcome. A resume that claims everything reads as a resume that claims nothing —
and the person reading it has read a thousand of them.
