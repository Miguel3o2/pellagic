# Troubleshooting

## The verification code has not arrived

- Give it a couple of minutes, then check the spam folder.
- Choose **Resend code** on the verification page. Codes expire after ten
  minutes, so an older one will not work even if you find it.
- If the page itself shows a note that email is not configured, the service is
  running in a local mode where codes are printed to the server's console instead
  of being emailed. That is a matter for whoever runs the service — nothing you
  can do from your side will make it send.
- If the service's mail server is briefly refusing to send, the code is not
  delivered and nothing arrives. The service does not fall back to writing it
  somewhere you could read; choose **Resend code** in a few minutes.

## The password reset code has not arrived

The same rules apply: check the spam folder, and choose **Send a new code** on the
reset page. A reset code is single-use, so if you asked twice, only the newest one
works.

If you signed up with Google or GitHub, the email says there is no password on the
account instead of sending a code — use that button on the sign-in page.

Note that the sign-in page answers "if that address has an account here, a reset
code is on its way" whether or not one does. That is deliberate, so if no email
arrives, the address on the account may be spelled differently from the one you
entered.

## "Sign-up is limited to Gmail addresses"

That is the current policy for this deployment, not a fault. Use a Gmail address.

Remember that `your.name+anything@gmail.com`, `yourname@gmail.com` and
`yourname@googlemail.com` are all the same mailbox, so a variation of an address
you already registered with is rejected as a duplicate. Use the original
spelling, or any spelling of the same address, to sign in.

## A button is greyed out

| Button | Why |
| --- | --- |
| **AI edit**, **Suggestions** | No model provider is configured for this deployment. **Auto-edit to match** still works — it is deterministic and always available. |
| **Export PDF**, **Export DOCX** | There is no resume in the workspace yet. |
| **Refresh boards**, **Match roles** | Sourcing is switched off for this deployment, or it is still reading the board status. When it is on, the buttons work; the refresh cooldown is enforced by the server. |
| **Verify email** | The code field needs all six digits before it will submit. |
| **Set new password and sign in** | Needs the six-digit code, and both password boxes filled in with at least eight characters each. |
| **Billing not connected** on the pricing page | The backend does not have all six Stripe values: the secret key, webhook secret and four price IDs. Starter and Pro are granted by the operator until they are set; Free is usable without a card. |
| **Start checkout** returns 503 | The same missing Stripe configuration. Check `/api/config`; `billing.enabled` is false until every value is present. |
| The Stripe webhook returns 400 | The `Stripe-Signature` header is missing or does not match `STRIPE_WEBHOOK_SECRET`. Locally, use the secret printed by `stripe listen`; do not use the dashboard secret for a CLI forwarder. |

## The result panel says "AI draft discarded"

That is the product working, not failing. A model provider is configured, the
model was asked to add its suggestions inside `[square brackets]` without touching
anything else, and it rewrote the resume anyway — or put something outside the
brackets. Rather than show you a resume that says things your own history does not
support, the page throws that draft away and shows the automatic editor's work,
with a note saying what happened.

Nothing is wrong with your account and nothing is wrong with the deployment. Run
**AI edit** again and the model often complies on the second attempt. If it
consistently does not, use **Auto-edit to match**: it is deterministic, it is
always available, and it never inserts anything.

## Sourcing shows no postings

Choose **Refresh boards** once. The first read of a large board can take a little
while, and the page only shows postings after a read has completed. If the page
says no boards are configured, that is a deployment setting rather than something
you can change from your side.

If a refresh finishes but one board failed, the postings from the other boards
still arrive and the failing board is named. Try again after the cooldown rather
than pressing repeatedly: a manual refresh is limited to one every five minutes.

## “Save a resume on your account first”

Sourcing scores a posting before it saves it, so it needs the resume you keep on
**Account → Resume**. Add or save a version there, then return to Sourcing. A
resume in the evaluation workspace is not automatically copied to the account.

## A sourced role I saved disappeared from the feed

The employer's board stopped listing it. The tracker row remains, with its report
and score, and can still be opened from **Tracker**. Sourcing keeps the feed to
currently listed postings so it does not offer roles that are no longer open.

## “Nothing new to score”

Every posting currently in the feed has a decision — saved or passed over. Refresh
the boards to look for new postings, or tick **Re-score roles I passed over** after
changing your resume. Saved decisions are not re-scored by that option.

## My report disappeared

A report you have not saved lives in the browser session. Closing the tab or the
browser clears it, and it is not stored against your account.

Two ways out. **Save to tracker** on the report keeps it against your account, so
it is still there next time — see [Your tracker](your-tracker.md). Or run the
evaluation again: the workspace keeps your last resume draft for the life of the
session, and you can always paste the resume fresh.

## I want to keep a score

Choose **Save to tracker** on the report. The role, the posting and the report go
into your account, and the score with them — you can read it back, and move the
role along as the hiring does.

If you would rather keep a copy outside the product, export the resume as PDF or
DOCX from the workspace and keep your own notes beside it.

## The score looks too low

It is almost always the lexical limit rather than a real mismatch:

- **Name the tools you actually used.** If the resume says "built a recommender"
  and the posting says "retrieval", the term may not be credited. The fix is
  specificity about real work, not invention.
- **Read the Evidence section.** A requirement showing **No supporting line
  recovered** means the resume never states it in matchable words.
- **Check the posting was pasted in full**, requirements included. The evidence
  section is built from those requirement lines.
- **Read Confidence.** A low confidence number means there was thin material to
  work with, so treat the score as provisional.

## My upload did not work

Accepted formats are `.txt`, `.md`, `.text`, `.pdf` and `.docx`.

A PDF that is a picture of a page — a scan, or an export from a design tool with
no text layer — contains no text to extract, so nothing comes through. Paste the
text instead; it is the most predictable route in any case.

## The role library shows scores that are not mine

Correct. The library scores a bundled sample resume so you can watch the model
work across six different postings. Your own numbers come from the workspace.

## Does anything here cost money?

No in this build. Billing is not connected, so Starter and Pro cannot be bought
and an operator grants them manually. Free includes evaluations, sourcing, the
tracker and resume versions; automation needs a granted plan and the browser
extension.
