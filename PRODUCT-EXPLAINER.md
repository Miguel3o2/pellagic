# Pelagic — how to explain the product

> Internal GTM script. Use it for design-partner calls, community posts, warm
> intros, and investor learning conversations. Do not cold-pitch investors before
> the Day 45 gate. Do not promise interviews, an ATS win, or unattended
> applications.

**The trust boundary in one line:** the model may draft, the evidence decides,
and the person approves.

---

## 1. The one-sentence version

Pelagic reads a resume against one real job posting and shows, with evidence,
which requirements the resume actually proves, which it does not, and what to
change before applying.

## 2. The 30-second version

Most job seekers send the same resume to dozens of roles and never learn why it
failed. Pelagic reads one resume against one real posting and gives a
deterministic score with the exact lines that support it. It shows the gaps as
gaps, never as invented skills. Then it prepares a tailored application packet —
resume changes and drafts of the questions it can support — and puts every change
and every sensitive answer in front of you for review. You approve; it does not
apply behind your back.

## 3. The 2-minute version

**The problem.** Applying is a black box. A rejection could mean a missing skill,
a weak evidence line, an ATS parse problem, or a role that was already filled.
Without a reason, people keep sending the same resume and get the same result.
The tools that promise to help usually make it worse: resume writers invent
experience, keyword scanners optimize for the parser instead of the reader, and
auto-appliers increase volume without improving fit.

**The product.** Pelagic starts with one resume and one real posting. It returns
five axis scores and, for each requirement, the line in your resume that proves
it — or a gap. The score is deterministic and explainable. It never inserts a
skill you do not have. You can see exactly what to fix before you apply.

**The application session.** When you are ready, Pelagic prepares the
application: a tailored resume, a cover letter, and drafts of the questions it
can support. Every resume change names the line it came from. Every answer
carries its evidence and a confidence. Sensitive questions and legal attestations
are never silently answered. The AI can draft them, but you confirm each one.
The browser extension fills only what you approved, never clicks a legal
checkbox, and stops when a required question has no confirmed answer.

**The boundary.** The model is an assistant, not the authority. If the evidence
does not support a claim, the draft is discarded whole and the original resume
stays. If a question is sensitive or legal, the extension brings the tab forward
and waits for you. The product is prepare-and-review, not unattended submission.

**The ask.** Try it on your last application. Tell me the one place the report
was wrong or the one gap it found that you did not know about.

## 4. The five-minute demo

Use a real posting and a resume the person is willing to share. Do not use a
polished demo resume; the value is in the real gaps.

1. **Start with the report, not the upload.** “Here is the role. Here is the
   resume. Before I show the score, what do you think this resume proves?”
2. **Show the score and the evidence.** Open one requirement that passed and one
   that failed. Point at the exact line. “The score is not a model opinion; this
   is the line that supports it.”
3. **Show a gap.** “This role asks for Kubernetes. The resume has Docker and AWS
   but not Kubernetes. The product says gap, not ‘add Kubernetes.’”
4. **Show the edit.** Open the resume diff. “This change only tightens a line
   that already exists. Every change names its evidence. If the model invents a
   claim, the whole draft is rejected.”
5. **Show the application packet.** Open the review drawer. “Here are the
   answers it could support, the evidence behind each one, and the flags. The
   resume diff is on the left; the answers are on the right.”
6. **Show the sensitive/legal gate.** “This question is sensitive. The AI may
   draft it, but I have to confirm it item by item before the packet can be
   released. This legal attestation is never auto-checked.”
7. **Show the extension stop.** Open a form with a required legal checkbox. “The
   extension fills the approved answers, then stops here and brings the tab
   forward. It will not check this for me.”
8. **Close with one action.** “Try it on your last application. If the report
   finds one gap you did not know about, that is the product working.”

**Demo rules:**

- Use a real posting. A fake posting makes the gaps feel fake.
- Show one failure. A demo with only green checks looks like a keyword scanner.
- Never say “the AI applies for you.” Say “the AI prepares; you approve.”
- Do not show a legal checkbox being clicked. The stop is the feature.
- If the composer is off in the demo environment, show the deterministic report
  and the review drawer with the packet fields. Say the AI draft is optional and
  review-only.

---

## 5. Audience variants

### Mid-level software engineer (the ICP)

“You are applying to 20+ roles and changing the same resume each time. Pelagic
shows which requirements your resume actually proves for one posting, so you
stop guessing. Then it prepares the application and lets you review every
change.”

**Lead with:** time saved, gaps found, no invented experience.

### Career switcher or bootcamp graduate

“You have the projects but not the keywords a recruiter scans for. Pelagic shows
which requirements your resume proves and which gaps are real, without telling
you to lie. It helps you tell the truth in the language of the role.”

**Lead with:** evidence for non-traditional experience, honest gap framing.

### Senior or staff engineer

“You do not need help applying. You need to know whether a role is worth the
time and whether your resume proves the scope they are asking for. Pelagic gives
you the evidence and the gaps before you spend an hour on the form.”

**Lead with:** signal, not volume; scope and evidence; review control.

### Recruiter, coach, or bootcamp instructor

“Your people get the same rejection with no reason. Pelagic gives them a
deterministic report they can act on, and an application packet they still
review. It does not auto-apply or invent experience.”

**Lead with:** a tool you can recommend without risking your reputation.

### Design partner

“I am onboarding five people personally. You get Pro free for 60 days. I ask for
one 20-minute call now, one after two weeks, and a blunt review of the report.
No obligation to pay.”

**Lead with:** the exchange, the time cost, and the honesty.

### Warm investor or operator (learning conversation only)

“I am building the evidence layer for the application. The product shows which
requirements a resume proves for a specific role, then prepares the application
with a human review gate. The interesting question is whether explainable fit
changes what people apply to, not whether it writes more applications.”

**Lead with:** the insight, the wedge, and the guardrail. Do not ask for money
before the Day 45 gate.

---

## 6. Objection handling

**“Isn’t this just ChatGPT?”**

“ChatGPT can write anything. Pelagic checks every claim against the resume and
the profile. The score is deterministic, the evidence is visible, and a draft
with one invented fact is discarded whole. The model is optional; the evidence
is the product.”

**“I already use an ATS scanner.”**

“A scanner tells you which keywords are missing. Pelagic tells you which
requirements your resume actually proves, which gaps are real, and what to change
without inventing anything. It is a fit and evidence tool, not a keyword
density tool.”

**“I don’t want AI applying for me.”**

“It does not apply for you. It prepares the packet, and you approve it. The
extension never clicks a legal checkbox and stops on any required question it
cannot answer from your confirmed material.”

**“Will it invent experience?”**

“No. Every resume change must name a line from your resume or profile, and every
word outside a bracketed addition must already exist in that evidence. If the
model invents a claim, the whole draft is rejected and the original resume
stays.”

**“Why not just auto-apply everywhere?”**

“Volume is the problem, not the solution. Auto-applying increases the number of
rejections without improving fit, and it puts your accounts at risk. Pelagic
optimizes for the application you should send, not the number you can send.”

**“Is my resume safe?”**

“The resume is used for your evaluation and application. Training-corpus storage
is opt-in, separate, and off by default. You can delete your account and the
data that goes with it. The product does not sell resume data.”

**“Why should I pay?”**

“The free tier shows the report. Starter is $19 a month for the application
workflow; Pro is $79 for the higher limits. If the report does not find a gap or
save you time on one real application, do not pay.”

**“Does it work for non-tech roles?”**

“The scoring is role-family based, not keyword based. It works best when the
posting has clear requirements. If the role is vague, the report will be vague;
that is a signal too.”

**“I can do this myself.”**

“You can. The question is whether you can do it consistently for every
application and remember which evidence line supports which claim. Pelagic makes
that repeatable and shows its work.”

**“Is the AI required?”**

“No. The deterministic report works without a model. The AI draft is optional,
off by default, and review-only. You can use the product without it.”

---

## 7. How to tell someone in person

Use this sequence. It takes about two minutes and ends with one ask.

1. **Context:** “What are you applying to right now?”
2. **Problem:** “When one of those rejects you, do you know why?”
3. **Insight:** “Most people change the resume without knowing which requirement
   failed. That is the loop Pelagic breaks.”
4. **Demo:** “Send me your last posting and resume. I will show you the report.”
5. **Boundary:** “It will not invent anything or apply for you. It prepares and
   you approve.”
6. **Ask:** “If it finds one gap you did not know about, will you try it on the
   next application?”

Do not lead with the AI. Lead with the black box and the evidence.

## 8. How to tell someone in writing

**Warm intro request**

> Hi [name] — I’m building Pelagic, a tool that shows which requirements a
> resume actually proves for a specific job. I’m looking for five [role] in
> [community] to try it before launch. Is there one person you’d introduce me
> to? I’ll send a two-line note they can ignore.

**Direct message**

> I saw your post about [specific problem]. I’m building a report that shows
> which requirements your resume proves and which it doesn’t, against one real
> posting. Would you try it on your last application and tell me where it is
> wrong? No pitch, no card.

**Follow-up after a demo**

> Thanks for the [role] posting. The report found [one specific gap] and
> [one specific strength]. If you try the next one, send me the result and I’ll
> look at it personally. If it is not useful, tell me that too.

---

## 9. What not to say

- “AI applies to jobs for you.” It prepares; the person approves.
- “Guaranteed interviews.” No product can guarantee that.
- “Beat the ATS.” The product is not an ATS bypass.
- “Replace your judgment.” The product is built to keep the person in the loop.
- “It works for every role.” It works best with clear requirements.
- “The AI is always on.” It is off by default and optional.
- “We have traction” before the Day 45 gate measures it.

## 10. Who to tell first

1. Five people in the ICP who applied to a role in the last two weeks.
2. Three design partners who will do a 20-minute call and a two-week follow-up.
3. Two career coaches or bootcamp instructors who can recommend it without
   risking their reputation.
4. Warm operators and advisors who know the hiring market. Learning
   conversation, not a raise.
5. Investors only after the Day 45 gate: 20–50 activated users, 3–5 paying
   customers or pilots, and a retention signal.

## 11. The follow-up cadence

- **Same day:** one-line recap, the report link, and the one gap it found.
- **Day 2:** “What felt wrong in the report?” Do not ask for a testimonial yet.
- **Day 7:** invite to a 20-minute call; ask what they would pay for.
- **Day 14:** ask for a testimonial or a paid conversion if they got value.
- **Day 30:** ask for one introduction to someone with the same problem.

Three touches, then stop. A polite no is data.

## 12. The one thing to remember

The product is not “AI writes your application.” It is “you can see what your
resume proves, and you approve what gets sent.” If the conversation drifts into
volume or automation, bring it back to evidence and control.
