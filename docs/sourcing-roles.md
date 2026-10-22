# Sourcing roles

Sourcing is at `/sourcing`, and you must be signed in to reach it. It reads
public postings from employers' own applicant tracking systems, scores them
against the resume on your account, and puts the strong ones in your tracker with
the report attached.

It does not apply to anything. Applying is still the browser extension's job,
where you are signed in to the employer's site and a person is present.

## Before the first run

Keep a resume on your account: **Account → Resume**. Sourcing scores against the
newest version, so if you edit the resume and save a new version, later match
runs use the new text. A role already in the tracker keeps the report it was
saved with; re-score it from the tracker if the newer resume changes the answer.

Until a resume exists, **Match roles** and **Save to tracker** are disabled and
the page links you to the resume panel. Reading and searching the shared feed
still works.

## Refreshing the boards

**Refresh boards** reads every configured board now. The read is shared by the
whole deployment, so two people pressing it at once do not double the work, and a
manual refresh is held to one every five minutes. The default set is Stripe,
Datadog and Figma (Greenhouse), Linear and PostHog (Ashby), and Spotify (Lever).

A refresh is not all-or-nothing: if one employer's board is down, the postings
from the others still arrive and the page names the board that failed. A board
that stops listing a posting removes it from the feed; the row is kept as
history rather than deleted, so an old match still explains itself later. A board
cut off by the per-board cap is not allowed to remove anything it simply did not
include.

The first read of a large board can take a while. Later reads use the shared
cache, and the scheduled refresh runs in the background.

## Finding a posting

Search by title or company, filter to one provider, and use **Details** to read
the posting text without leaving Pelagic. **Open posting** goes to the employer's
own page.

Each row says what this account has decided:

| Label | Meaning |
| --- | --- |
| **Not scored** | Sourcing has not scored this posting against your resume yet. |
| **Scored N · passed over** | It was scored and passed over. The reason is in the detail; the skip is remembered. |
| **Saved · N** | It is in your tracker with a score of N. |
| **Saved earlier · row removed** | You saved it once, then removed the tracker row. You can save it again. |

## Matching a batch

**Match roles** scores up to 25 postings you have not decided about. Anything at
or above the minimum score (70 by default, the same cutoff automation uses) is
saved to your tracker with its report, source marked as sourced, and is ready for
the automation engine. Anything below it is remembered as passed over, with the
score and a short reason.

That memory is the point: the next run spends its budget on new postings rather
than re-scoring the same weak leads. If you change your resume, tick **Re-score
roles I passed over** and run it again. Saved decisions are never thrown away by
that button; only the skips are forgotten.

A score above the threshold is not the only gate. The scorer is lexical, so
shared vocabulary can lift an adjacent title over the line. If the posting title
and every title-like line in your resume belong to confidently different
families — for example a product-manager posting against a resume whose roles are
all engineering — the role is remembered as skipped with its score and the
reason, instead of being saved. Ambiguous titles are left to the score, and a
resume that lists both engineering and product roles can match either. **Save to
tracker** overrides this for one role, because that is your explicit decision.

Matching is bounded on purpose. A run can add at most 25 tracker rows, and the
automation engine still applies its own eligibility rules on top: the role must
be **Saved**, have a report, have a link, score at least 70, and have no earlier
attempt.

## Saving one role yourself

**Save to tracker** scores the posting against your current resume and adds it
immediately, even if it is below the match threshold. That is a deliberate
choice, not a bug: matching is a bulk filter, while saving one role is you saying
you want it. The row arrives with the report attached and the source `SOURCED`.

If the same posting is already in your tracker, saving refreshes that row rather
than adding a near-copy.

## What sourcing does not do

- It does not copy another job board's listings. It reads the employer's own
  public ATS feed.
- It does not sign in to a job board, store a password, or solve a CAPTCHA.
- It does not apply, message a recruiter, or send your resume anywhere.
- It does not invent experience to make a role fit. A missing skill stays a gap
  in the report.
- It does not promise a posting is still open. The board is the source of truth;
  if the employer removes the posting, the next refresh marks it inactive.

## Privacy and limits

The postings are public and shared by every account: they contain no resume text
and no personal decision. What is yours is the match table — whether you saved or
skipped a posting, the score, the reason, and the link to your tracker row.
Deleting your account deletes those decisions and the tracker rows with them;
the shared public postings remain because they are not anyone's personal data.

Two operational limits are worth knowing. The third-party boards can be slow,
rate-limited or briefly unavailable, and a partial refresh is still a partial
answer. And the scheduler is single-instance: if the service is ever run as
several replicas, each replica would try to refresh on its own schedule until a
shared lock is added.
