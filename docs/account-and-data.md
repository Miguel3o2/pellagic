# Your account and data

Your account page is at `/account`, and you must be signed in to reach it.

## Profile

Your name, with **Save name** to change it. Your email address is fixed — it is
the identity every session is tied to, and there is no email-change flow.

## Terms and privacy

Creating an account requires ticking the box that accepts the Terms of Service
and the Privacy Policy. The server records which version you saw and when; the
account page shows that record under **Your data**. If either document changes,
a form loaded before the change is refused rather than recording agreement to
text it never displayed — reload and try again. Accounts created before this was
recorded show "not recorded" instead of an invented date.

Social sign-in records the same acceptance from the line beside the provider
buttons.

## Downloading your data

**Download my data** under **Your data** saves one JSON file containing your
profile, resume versions, saved roles and their reports, sourcing decisions,
application answers, automation history and plan.

It does not contain your password, verification or reset codes, sign-in tokens,
or anything belonging to another account. The optional encrypted resume corpus
is not included either; it is research storage rather than an account record, and
the file says so. Deleting the account still removes every corpus file tied to
it.

## Analytics

Product analytics is off by default. If the operator has configured it, a
first-visit prompt asks whether to allow anonymous usage events. Nothing is sent
and no analytics identifier is stored until you allow it. You can change the
choice at any time under **Analytics** on the account page; turning it off also
forgets the anonymous identifier.

## Resume

**Account → Resume** keeps the resume on the server, as a version log. The newest
version is the one sourcing and the automation engine use. Saving text that is
identical to the current version does not write a new one; an actual edit writes a
new version, and the account keeps the newest twenty.

**Open** loads a version into the editor. Saving it again makes that text current.
**Remove** deletes a version, but not an application that was already prepared:
the application packet froze its own copy of the text, so pruning history cannot
rewrite what was sent.

You do not have to keep a resume on the account to score a role in the workspace;
that still uses the copy in your browser. Sourcing and automation do need it.

## Password

Enter your current password, a new one, and the new one again, then choose
**Update password**. Passwords are between eight and 72 characters.

If you signed up through Google or GitHub and never set a password, this panel
tells you so instead of offering a change. There is no password to change, and
that is not an error.

Changing the password signs out every other session: every token issued before
the change stops working on its next request. This browser is handed a fresh
token in the same breath, so it stays signed in.

## Forgotten password

**Forgot your password?** on the sign-in page asks for an email address and sends
a six-digit code to it. Enter the code with a new password and you are signed in
straight away.

Three things about that flow are deliberate:

- **The reply never says whether the address has an account here.** It answers
  the same way either way, so it cannot be used to find out who is registered.
  The email is the only thing that knows.
- **The code is single-use and expires in ten minutes.** Asking for another
  replaces the one before it.
- **Completing the reset signs out every other session**, which is the reason to
  reset a password you think someone else has. The browser you reset from is
  handed a fresh token, so it stays signed in.

If the account signs in with Google or GitHub there is no password to reset, and
the email says so instead of sending a code that could not be used.

Reading the code out of your inbox also confirms the address, so an account that
was created and never confirmed can be finished from here rather than started
again.

## Session

**Sign out** clears the session on this device.

It is worth being precise about what that does. Signing out is a local act: the
token is forgotten here, but it remains valid until it expires, so a copy taken
earlier would still work until then. Signing out on a shared machine is worth
doing; it is not a remote kill switch for a token somebody has already captured.

**Changing the password is that kill switch.** It retires every token issued
before the change, so a session someone else is holding stops working on their
next request rather than whenever the token would have expired anyway.

## Deleting your account

**Delete my account** is permanent. To use it you type your email address to
confirm, plus your password if the account has one.

Everything the service holds goes with it, including every saved role, every
report attached to one, every resume version kept on the account, every
consented keyword-corpus file including AI suggestion feedback, and every
sourcing decision you made. The shared
public postings are not personal data and remain. The confirmation step exists
because there is no undo.

## Where your reports live

This is the part most people are surprised by, so it is worth stating plainly:

- **A report you have not saved lives in your browser session.** It survives
  moving between pages, and it is gone when the tab or browser closes.
- **A report you saved lives in your account.** Choosing **Save to tracker** puts
  the report on the server against your account, where it stays until you remove
  the role or delete the account — so it is still there tomorrow. See
  [Your tracker](your-tracker.md).
- **Deleting your account deletes your saved roles**, and the reports with them.
  It does not, and cannot, reach anything that only ever lived in the browser.
- **A resume you keep on the account is stored on the server**, as a version log.
  Each save is a new version unless the text is unchanged, the newest version is
  the one sourcing and the automation engine use, and the account keeps the last twenty.
  Keeping one is optional for a one-off evaluation — the workspace still reads
  the copy held in your browser — but sourcing and automation need it.

So if you want an outcome to last, save the role to your tracker, or export the
resume as PDF or DOCX and keep your notes beside it.

## The keyword corpus (opt-in)

The Evaluate page may show an optional checkbox: **Store this resume to improve
keyword evidence.** It is off by default, and an evaluation works exactly the
same whether or not you tick it.

If you do tick it, the resume text is stored encrypted at rest, outside the web
root, for up to 365 days. The corpus is linked to your signed-in account by a
one-way hash, so an anonymous API caller cannot opt in: there would be no
account whose deletion could remove the sample. A separate file records only
de-identified keyword observations — the term, whether your resume matched it,
the report score, and coarse posting context. That second file contains no
resume text. The corpus is used to measure which keywords are associated with
better reports.

The AI editor acts on a missing keyword only when the evidence supports it. A
**verified** addition needs enough matched and missing examples and a measured
score lift above the configured threshold. Below that bar, an **experimental**
suggestion is offered only when your resume already shows adjacent evidence for
the term, and it never changes the score. A term with no adjacent evidence is
left out rather than guessed at. Correlation is not causation: clearing the
threshold means "there is enough evidence to use this", not that adding the term
guarantees a better score.

After an AI edit you may also tick **Record my decisions about these
suggestions.** That writes a third, separate file: whether you accepted, changed
or discarded the draft, plus the keyword, tier, sample size, observed lift,
matched and missing counts, and coarse posting context. It contains no resume
text and no job description. That stream is feedback about the panel, not
score-lift evidence, and the effectiveness gate never reads it.

Deleting your account deletes the corpus files that belong to it, including the
suggestion feedback. The corpus stores a one-way hash of the account, not the
email address, so deletion is an exact file delete. Samples also expire
automatically after the retention window.

## Sourcing

Sourcing at `/sourcing` reads public postings from employers' own applicant
tracking systems. The postings are shared by every account and contain nothing
about you; the decisions are personal. A decision says whether you saved or
passed over a posting, the score behind it, the reason, and — when you saved it —
which tracker row it became.

A match run scores against the current resume on your account and only writes a
tracker row for a role at or above the threshold. A role below it is recorded as
passed over, so the next run does not spend its budget on the same weak lead.
Deleting the account deletes your decisions and tracker rows; the shared public
postings are not personal data and remain.

## Automation

Automation is off until you turn it on. It is separate from the plan: a plan says
how many applications a month you have been granted, and the automation switch
says the service may prepare and authorise them without showing you each one.
Turning it off stops new work immediately; it does not cancel the plan.

While it is on, the service prepares an application for a saved role, uses the
resume on your account, and puts the frozen packet in a queue. Your browser
claims one packet at a time, fills the employer's real form in the session you
are already signed in to, and reports back whether it was sent. Nothing is filled
from a stored job-board password, and a CAPTCHA is left for you rather than
solved.

The runner repeats the answers you save under **Account → Application answers**:
your name, phone, location, links, whether you are authorized to work, whether
you need sponsorship, salary expectation, notice period and how you heard about
the role. It does not infer one. A required question that is blank, a CAPTCHA, a
multi-step form or a required consent checkbox stops the run and leaves the tab
open for you. Your race, gender, veteran status and disability status are not
stored at all, so a form that requires one is stopped rather than answered.

Only a reported submission counts against your allowance. A failure or a form
that could not be completed costs nothing. The ledger keeps one row per
application sent, and removing the role afterwards does not refund it — the
application really went out.

Each task records the packet it would send, the reason it was skipped if it never
got that far, and its outcome. Deleting a saved role removes its tasks; deleting
your account removes the subscription, the queue and the ledger with it.

## What the service stores about you

An account consists of: a name, an email address, a password hash (never the
password itself), whether the address has been confirmed, and when you last
signed in.

Beyond that it stores only what you save: your tracker rows — the role's
details, the posting text, the report, the pipeline status and your note — any
resume versions you keep on the account: the text, the filename it arrived
under, its SHA-256, and when it was saved; if you opt a submission into the
keyword corpus, the encrypted resume text, a one-way account hash, the
de-identified keyword observations described above, and any AI suggestion
feedback you chose to record; your sourcing decisions:
whether you saved or passed over a public posting, the score, the reason, and
the tracker row it became; and the application answers you enter for the
runner: your name parts, contact details, links, work authorization,
sponsorship, salary expectation, notice period and how you heard about the role.
If automation is on, it also stores your plan and allowance, the queue of
prepared applications with the packet each one would send, and a ledger of
applications actually sent. Each role also keeps
a short history of the moves you made on it — saved, applied for, interviewing —
with the date each one happened, which is what lets the tracker tell you a role
has been waiting nine days. Nothing else is stored.

If the operator has enabled the experimental second-opinion model, the resume and
posting text for that evaluation are sent to the model service for that request.
That is the only outbound copy, and the service does not persist it or use it for
training. If the model is off or unavailable, nothing is sent. The deterministic
score is always computed inside the app and remains the report's score.

The browser extension keeps the Pelagic sign-in token, the last result and the
tab of a form waiting for you in the browser's session-only extension storage,
which is cleared when the browser closes. It keeps the API and site addresses in
ordinary extension storage. It does not receive or store a job-board password.
When it sends an application, it attaches a PDF generated from the frozen resume
text; the file is handed to the employer's form, not kept by the extension. A
submitted tab is closed; a blocked one stays open so you can finish it.

The verification codes and password reset codes emailed to you are stored only as
a hash as well, so a leaked database cannot hand over a signup or a reset that was
still in progress. Codes expire ten minutes after they are issued.
