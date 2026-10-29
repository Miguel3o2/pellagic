# Dataset card: synthetic resume/posting pairs

## What it is

`ml/generate_dataset.mjs` produces fictional resumes and job postings from a
fixed set of role templates, skill names, evidence phrases, companies, names,
and locations. Every pair is scored by the real TypeScript scorer
(`src/lib/evaluate.ts`) through Vite SSR. The label is the report's `overall`
field.

The default run is:

| Property | Value |
| --- | --- |
| Generator seed | `42` |
| Job groups | 200 |
| Resume variants per job | 10 |
| Rows | 2,000 |
| Split | 1,600 train / 200 validation / 200 test |
| Label range | 43-94 |
| Label mean | 70.74 |
| Verdicts | 492 strong, 522 good, 660 fair, 326 weak |

The split is by **job group**, not by row. All ten variants of a posting are in
one split, so validation and test postings are unseen during training.

## How a row is made

1. Pick a role template and a synthetic company/location.
2. Vary seniority and required years; drop zero to two skills.
3. Build a posting that names the required skills twice and asks for
   production ownership.
4. Build a resume with a controlled overlap band (0 to 1), varied tenure and
   seniority, and a domain match or mismatch.
5. Evidence only the skills the synthetic resume is supposed to have. Missing
   skills are left out, not inserted.
6. Score the pair with the deterministic TypeScript scorer.
7. Store the resume, posting text, score, verdict, axes, and per-skill status.

Some resumes include a distractor sentence containing `storage`, `research`,
`algorithms`, `partner`, `specs`, `philosophy`, `reactive`, and `average`. These
are collision tests. The scorer's whole-term boundary keeps them from counting
as RAG, search, Go, NER, ECS, HIPAA, React, or RAG. The model is expected to
learn the same distinction, not a substring shortcut.

## Intended use

- Offline distillation and evaluation of a small cross-encoder.
- Checking whether a reranker can approximate the deterministic scorer on
  held-out synthetic postings.
- A reproducible baseline before collecting human-reviewed pairs.

## Not intended use

- Training on customer resumes or account data. None is read.
- Replacing the deterministic scorer or the resume-edit guard.
- Making hiring decisions or claiming a resume is a good fit in the product.
- Measuring real-world hiring quality. The labels are the scorer's own output,
  so the metrics measure agreement with that teacher, not ground truth.
- Generating resume text. The task is a score, not a generation.

## Known biases and gaps

- **Template bias.** The postings and resumes share a small vocabulary. A model
  can learn template-specific cues that do not transfer to real postings.
- **Teacher bias.** The deterministic scorer is lexical and heuristic. The model
  distills its blind spots as well as its signal.
- **No human labels.** There is no human-reviewed relevance judgment in this
  dataset. The test metrics cannot establish hiring validity.
- **Synthetic names and companies.** `example.com` addresses and fictional
  employers are used deliberately; no real person or customer is represented.
- **Collision coverage is finite.** The distractor sentence covers the
  substring collisions that were found and fixed, not every possible one.

## Reproducing

```powershell
npm run ml:generate
```

The generator writes `ml/data/synthetic.jsonl` and
`ml/data/synthetic.meta.json`. Both are ignored by git because they are
generated artifacts. The generator itself and this card are tracked.
