import test from 'node:test';
import assert from 'node:assert/strict';

// The filler is a browser script, but its matching rules are pure and must not
// depend on a DOM. Importing it here sets globalThis.PelagicFiller.
import '../filler.js';

const filler = globalThis.PelagicFiller;

test('classifies the identity answers a form asks for', () => {
  assert.equal(filler.classifySignals('Email address'), 'email');
  assert.equal(filler.classifySignals('E-mail'), 'email');
  assert.equal(filler.classifySignals('First name'), 'firstName');
  assert.equal(filler.classifySignals('Given name'), 'firstName');
  assert.equal(filler.classifySignals('Last name'), 'lastName');
  assert.equal(filler.classifySignals('Surname'), 'lastName');
  assert.equal(filler.classifySignals('Full name'), 'fullName');
  assert.equal(filler.classifySignals('Phone number'), 'phone');
  assert.equal(filler.classifySignals('Mobile'), 'phone');
});

test('classifies the answers the profile stores', () => {
  assert.equal(filler.classifySignals('LinkedIn profile'), 'linkedin');
  assert.equal(filler.classifySignals('GitHub'), 'github');
  assert.equal(filler.classifySignals('Portfolio website'), 'website');
  assert.equal(filler.classifySignals('Expected salary'), 'salary');
  assert.equal(filler.classifySignals('Notice period'), 'notice');
  assert.equal(filler.classifySignals('When can you start?'), 'notice');
  assert.equal(filler.classifySignals('How did you hear about us?'), 'heard');
  assert.equal(filler.classifySignals('Current location'), 'location');
  assert.equal(filler.classifySignals('City'), 'location');
  assert.equal(filler.classifySignals('Cover letter'), 'coverLetter');
});

test('recognises the two-three-state legal questions', () => {
  assert.equal(filler.classifySignals('Are you legally authorized to work in this country?'), 'workAuthorized');
  assert.equal(filler.classifySignals('Do you have the right to work here?'), 'workAuthorized');
  assert.equal(filler.classifySignals('Will you now or in the future require sponsorship?'), 'sponsorship');
});

test('leaves sensitive and unrelated questions alone', () => {
  assert.equal(filler.classifySignals('Gender'), 'sensitive');
  assert.equal(filler.classifySignals('Race'), 'sensitive');
  assert.equal(filler.classifySignals('Veteran status'), 'sensitive');
  assert.equal(filler.classifySignals('Disability status'), 'sensitive');
  assert.equal(filler.classifySignals('Current salary'), 'sensitive');
  assert.equal(filler.classifySignals('Company name'), null);
  assert.equal(filler.classifySignals('School name'), null);
  assert.equal(filler.classifySignals('Why do you want to work here?'), 'coverLetter');
  assert.equal(filler.classifySignals(''), null);
});

test('does not mistake a company website for a personal one', () => {
  assert.equal(filler.classifySignals('Company website'), null);
  assert.equal(filler.classifySignals('Employer website URL'), null);
  assert.equal(filler.classifySignals('Personal website'), 'website');
});

test('maps the three-state answers to words, never to a guess', () => {
  assert.equal(filler.preference('YES'), 'Yes');
  assert.equal(filler.preference('NO'), 'No');
  assert.equal(filler.preference('PREFER_NOT_TO_SAY'), 'Prefer not to say');
  assert.equal(filler.preference(''), null);
  assert.equal(filler.preference(null), null);
  assert.equal(filler.preference('MAYBE'), null);
});

test('builds values from the profile and the frozen packet', () => {
  const context = {
    profile: {
      firstName: 'Priya',
      lastName: 'Raman',
      email: 'priya@example.com',
      workAuthorized: 'YES',
      requiresSponsorship: 'PREFER_NOT_TO_SAY',
    },
    packet: { coverLetter: 'Dear team,' },
  };
  assert.equal(filler.valueFor('fullName', context), 'Priya Raman');
  assert.equal(filler.valueFor('email', context), 'priya@example.com');
  assert.equal(filler.valueFor('workAuthorized', context), 'Yes');
  assert.equal(filler.valueFor('sponsorship', context), 'Prefer not to say');
  assert.equal(filler.valueFor('coverLetter', context), 'Dear team,');
  assert.equal(filler.valueFor('salary', context), undefined);
  assert.equal(filler.valueFor('firstName', { profile: {} }), undefined);
});

test('picks an option by exact text before a prefix', () => {
  const options = [
    { value: '', text: 'Select an option' },
    { value: 'yes', text: 'Yes' },
    { value: 'no', text: 'No' },
  ];
  assert.equal(filler.chooseOption(options, 'Yes').value, 'yes');
  assert.equal(filler.chooseOption(options, 'No').value, 'no');
  assert.equal(filler.chooseOption(options, 'Prefer not to say'), null);
  assert.equal(filler.chooseOption(options, ''), null);

  const sponsorship = [
    { value: 'y', text: 'Yes, I require sponsorship' },
    { value: 'n', text: 'No, I do not require sponsorship' },
  ];
  assert.equal(filler.chooseOption(sponsorship, 'Yes').value, 'y');
  assert.equal(filler.chooseOption(sponsorship, 'No').value, 'n');
});

test('normalises punctuation the way forms write it', () => {
  assert.equal(filler.norm('E-mail:'), 'e mail');
  assert.equal(filler.norm('First Name*'), 'first name');
  assert.equal(filler.norm(null), '');
});

test('classifies legal attestations before sensitive or profile fields', () => {
  assert.equal(filler.questionKind('I certify that the information is true'), 'LEGAL_ATTESTATION');
  assert.equal(filler.questionKind('I consent to a background check'), 'LEGAL_ATTESTATION');
  assert.equal(filler.questionKind('I agree to the terms and conditions'), 'LEGAL_ATTESTATION');
  // A legal consent that mentions a background check must not be treated as a
  // sensitive question, because the checkbox itself is never clicked.
  assert.equal(filler.questionKind('I consent to a background check', 'checkbox'), 'LEGAL_ATTESTATION');
});

test('classifies sensitive questions and keeps them out of the profile path', () => {
  assert.equal(filler.questionKind('Gender'), 'SENSITIVE');
  assert.equal(filler.questionKind('Veteran status'), 'SENSITIVE');
  assert.equal(filler.questionKind('Current salary'), 'SENSITIVE');
  assert.equal(filler.questionKind('Do you have a disability?'), 'SENSITIVE');
  assert.equal(filler.questionKind('Date of birth'), 'SENSITIVE');
  assert.equal(filler.questionKind('What is your current compensation?'), 'SENSITIVE');
});

test('classifies eligibility and profile questions without guessing', () => {
  assert.equal(filler.questionKind('What are your salary expectations?'), 'ELIGIBILITY');
  assert.equal(filler.questionKind('What is your notice period?'), 'ELIGIBILITY');
  assert.equal(filler.questionKind('Are you authorized to work in this country?'), 'ELIGIBILITY');
  assert.equal(filler.questionKind('Will you require sponsorship?'), 'ELIGIBILITY');
  assert.equal(filler.questionKind('Email address'), 'PROFILE_FACT');
  assert.equal(filler.questionKind('LinkedIn profile'), 'PROFILE_FACT');
  assert.equal(filler.questionKind('Why do you want to work here?', 'textarea'), 'FREE_TEXT');
});

test('extracts questions once and keeps the required flag and element', () => {
  const element = { id: 'q1' };
  const questions = filler.extractQuestions([
    { label: 'Why do you want to work here?', inputType: 'textarea', required: true, element },
    { label: 'Why do you want to work here?', inputType: 'textarea', required: true },
    'Gender',
  ]);
  assert.equal(questions.length, 2);
  assert.equal(questions[0].kind, 'FREE_TEXT');
  assert.equal(questions[0].required, true);
  assert.equal(questions[0].element, element);
  assert.equal(questions[1].kind, 'SENSITIVE');
  assert.equal(questions[1].required, false);
});

test('matches a frozen answer by exact wording first', () => {
  const answers = [
    { question: 'Why do you want to work at Acme?', answer: 'Because the team ships.' },
    { question: 'Tell us about a project.', answer: 'A ranking model.' },
  ];
  assert.equal(
    filler.matchAnswer('Why do you want to work at Acme?', answers).answer,
    'Because the team ships.'
  );
  assert.equal(filler.matchAnswer('Tell us about a project.', answers).answer, 'A ranking model.');
});

test('matches a wrapped label and a light paraphrase, but not an unrelated one', () => {
  const answers = [
    { question: 'Why do you want to work at Acme?', answer: 'Because the team ships.' },
  ];
  assert.equal(
    filler.matchAnswer('Why do you want to work at Acme? (required)', answers).answer,
    'Because the team ships.'
  );
  assert.equal(
    filler.matchAnswer('Why do you want to work at Acme', answers).answer,
    'Because the team ships.'
  );
  assert.equal(filler.matchAnswer('What is your greatest weakness?', answers), null);
});

test('treats a legacy answer as confirmed but a new unconfirmed answer as not', () => {
  assert.equal(filler.isConfirmed({ question: 'Gender', answer: 'Woman' }), true);
  assert.equal(
    filler.isConfirmed({ question: 'Gender', answer: 'Woman', explicitlyConfirmed: false }),
    false
  );
  assert.equal(
    filler.isConfirmed({ question: 'Gender', answer: 'Woman', explicitlyConfirmed: true }),
    true
  );
});

test('infers the answer kind when an old packet did not store one', () => {
  assert.equal(filler.isSensitiveAnswer({ question: 'Veteran status', answer: '' }), true);
  assert.equal(filler.isLegalAnswer({ question: 'I certify the information is true', answer: '' }), true);
  assert.equal(filler.isSensitiveAnswer({ question: 'Email address', answer: 'a@b.com' }), false);
});

test('never fills a legal checkbox and stops on a required one', () => {
  const legal = {
    question: 'I certify the information is true',
    answer: '',
    questionKind: 'LEGAL_ATTESTATION',
    explicitlyConfirmed: true,
  };
  assert.equal(
    filler.answerAction({ text: 'I certify the information is true', inputType: 'checkbox', required: false }, legal)
      .action,
    'skip'
  );
  const required = filler.answerAction(
    { text: 'I certify the information is true', inputType: 'checkbox', required: true },
    legal
  );
  assert.equal(required.action, 'block');
  assert.match(required.reason, /legal attestation/);
});

test('fills a legal text field only when the packet is confirmed and non-blank', () => {
  const question = { text: 'Signature', inputType: 'text', required: true };
  assert.equal(
    filler.answerAction(question, {
      question: 'Signature',
      answer: 'Priya Raman',
      questionKind: 'LEGAL_ATTESTATION',
      explicitlyConfirmed: false,
    }).action,
    'skip'
  );
  assert.equal(
    filler.answerAction(question, {
      question: 'Signature',
      answer: 'Priya Raman',
      questionKind: 'LEGAL_ATTESTATION',
      explicitlyConfirmed: true,
    }).action,
    'fill'
  );
});

test('blocks an unconfirmed sensitive answer and fills a confirmed one', () => {
  const question = { text: 'Gender', inputType: 'radio', required: false };
  const unconfirmed = filler.answerAction(question, {
    question: 'Gender',
    answer: 'Woman',
    questionKind: 'SENSITIVE',
    explicitlyConfirmed: false,
  });
  assert.equal(unconfirmed.action, 'block');
  assert.match(unconfirmed.reason, /not been confirmed/);
  assert.equal(
    filler.answerAction(question, {
      question: 'Gender',
      answer: 'Woman',
      questionKind: 'SENSITIVE',
      explicitlyConfirmed: true,
    }).action,
    'fill'
  );
});

test('leaves a blank ordinary answer alone and fills a supported one', () => {
  const question = { text: 'Why do you want to work here?', inputType: 'textarea', required: true };
  assert.equal(filler.answerAction(question, { question: 'Why?', answer: '' }).action, 'skip');
  assert.equal(
    filler.answerAction(question, {
      question: 'Why do you want to work here?',
      answer: 'Because the team ships.',
      questionKind: 'FREE_TEXT',
      explicitlyConfirmed: false,
    }).action,
    'fill'
  );
});
