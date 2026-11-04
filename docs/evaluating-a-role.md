# Evaluating a role

The workspace lives at `/evaluate`, and you must be signed in to open it.

## Choose the posting

**Job posting** is a dropdown listing the postings in the role library, plus one
final option: **Paste my own description**.

- **Pick a library posting** and the **Description** field fills in with the full
  posting text. It stays editable, which is useful for trimming it down or adding
  a requirement that matters to you.
- **Pick Paste my own description** and two extra fields appear, **Company** and
  **Title**, so the report can name what you were measuring against.

Pasting your own posting is the intended path for real use: copy the posting from
the job board and paste the whole thing, requirements included.

**The more complete the posting, the more complete the report.** The evidence
section is built from the posting's individual requirement lines, so a posting
pasted as one undifferentiated blob gives it noticeably less to work with.

## Supply the resume

There are two ways, and either is fine:

- **Upload a file.** Drag it onto the drop area, or choose **Upload**. Accepted
  formats are `.txt`, `.md`, `.text`, `.pdf` and `.docx`. PDF and Word files have
  their text extracted; plain text is read directly in your browser.
- **Paste it.** The text area below the drop area takes plain text. This is the
  most predictable route, because what you see in the box is exactly what gets
  scored.

**Reset to sample resume** puts the bundled example back, if you want to compare
against a known case.

## Run it

Choose **Run evaluation**. While it works, four stages tick past — normalising
both documents, matching skills and stack, applying the tenure and seniority
heuristics, then the ATS and action checks. The result opens on the report page.

## Working on the resume afterwards

Three controls can change your resume from this page:

| Control | What it does |
| --- | --- |
| **Auto-edit to match** | Rewrites your wording towards the posting and repairs ATS structure. Deterministic, and always available. |
| **AI edit** | Asks a language model to add the missing skills to your resume. It may only add, and everything it adds comes back in `[square brackets]`; a draft that rewrites the resume instead is discarded and the automatic editor answers. Each term is labelled as a measured addition or an unvalidated suggestion, and an unsupported term is left out. Off unless the operator has configured a provider. |
| **Suggestions** | Proposed changes to consider, rather than an applied rewrite. Off unless a model provider is configured. |

Nothing is applied silently. Where a result panel appears you get **Apply edited
resume**, **Discard**, and **Use edited version**. The details, including the
bracket convention for AI-proposed insertions, are in
[Editing your resume](editing-your-resume.md).

## Exporting

**Export PDF** and **Export DOCX** produce a clean, one-column file built from
the resume text currently in the workspace. Both are disabled until there is a
resume to export.

Export after applying an edit and you get the edited document. The export does
not include the report itself — if you want to keep the findings, keep your notes
alongside the file.

## Next

- [Reading your report](reading-your-report.md)
- [Editing your resume](editing-your-resume.md)
