# Your tracker

Your tracker is at `/tracker`, and you must be signed in to reach it. It is the
one place in Pelagic that remembers something between visits.

A report on its own is a session view: run an evaluation, read it, close the tab,
and it is gone. A **saved role** is different. It is kept against your account,
so you can come back to it tomorrow, or next month, and still read the report you
paid attention to at the time — and move it along as the hiring does.

## What a saved role is

One row per role you are pursuing. A row holds:

- the role's identity — title, company, location, and a link if you have one,
- the posting text, when you supplied or scored it,
- the report from the last evaluation of it, if there has been one,
- where it stands in your pipeline,
- a note, which is yours alone.

You can save a role before scoring it. Plenty of people do — save five roles
found at lunch, then work through them.

## Five ways to save a role

**From a report.** Run an evaluation, then choose **Save to tracker** in the
report's score panel. Everything comes with it: the posting, the score, and the
whole report, evidence and all. You never have to re-enter anything.

**From the role library.** Open **Role library**, pick a role, and choose **Save
to tracker**. The role and its posting come across; the score shown on that page
does not, because it was computed for the bundled sample resume. The row arrives
unscored, and **Score this posting** fills it in against your own resume.

**From somewhere else.** Choose **Add a role you found elsewhere** at the top of
the tracker and fill in what you have. Only a title or a company is required.
Pasting the posting text is optional but worth the trouble: with it saved,
**Score this posting** opens the workspace already filled in.

**From sourcing.** Open **Sourcing**, find a posting, and choose **Save to
tracker**. It is scored against the resume on your account before it is saved, so
the row arrives with its report and the source marked as sourced. A match run can
add several at once, but only roles at or above the threshold. See
[Sourcing roles](sourcing-roles.md).

**By accident, correctly.** Saving the same posting twice does not give you two
rows. A save refreshes the row that posting already has, matching on the link
when there is one and on title and company otherwise. Re-scoring a role after
editing your resume therefore updates the row rather than adding a near-copy of
it — which is what you want, because the newer report is the truer one.

## The pipeline

| Status | What it means |
| --- | --- |
| **Saved** | You are interested but have not applied. |
| **Applied** | An application is out. |
| **Interviewing** | In the process — screens, loops, take-homes. |
| **Offer** | An offer is on the table. |
| **Rejected** | Closed by them. |
| **Archived** | Done with it, either way. Kept for the history. |

Change it with the **Status** menu on the row. The pills along the top count what
is in each column and double as filters; **All** puts everything back.

Moving a role never changes its score. The number is what the evaluation
computed against your resume at the moment you ran it, and it stays that number.
A role you have since improved your resume for will read too low — re-score it
if that matters, and the row is updated in place.

## Notes

**Add a note** on any row for the things only you know: who referred you, the
recruiter's name, what the next step is, the date you said you would follow up.
Notes are free text you typed; nothing generates them. Clearing a note's text and
saving removes it.

## Reading a saved report again

A scored role offers **Open report**, which reads the report back from your
account rather than from the browser tab you made it in. It is the same report
page, with one addition: **Work on this posting** re-opens that exact posting in
the workspace, posting text and all, so you can edit the resume against it
without pasting anything again.

One thing to expect: the resume is **not** stored with the role. When you re-open
a posting, the workspace uses whatever resume is in front of it - the sample, your
last draft, the file you upload, or the copy you keep on **Account → Resume**.
Producing a fresh report means handing the resume over again, and the report
already saved on the row stays exactly as it was.

## Removing a role

**Remove** on a row, then confirm. There is no undo, and no archive of removed
rows — **Archived** is the status for "done with it", and **Remove** is for "I do
not want this here at all".

## What is stored, and where

Worth being straight about, because a saved report contains quotes lifted from
your resume:

- The role's details, the posting text, the pipeline status, your note, and the
  report are stored **against your account**, on the server.
- The report is kept exactly as it was produced. That is deliberate: it is
  history, and it should still read the way it was written even if the report
  page later gains a section.
- Your resume is **not stored with the role**. Only the passages the report quoted
  from it live in the report. A resume kept separately on **Account → Resume** is
  a version log, and removing the role does not remove it.
- Removing a role removes all of it. **Deleting your account removes every saved
  role with it** — the tracker does not outlive the account.

Nothing here is shared with anyone, and nothing is sent to an employer. The
tracker does not follow postings or notify you; a row changes only when you
change it.
