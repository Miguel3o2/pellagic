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
  assert.equal(filler.norm('First Name*'), 'first name');
  assert.equal(filler.norm(null), '');
});
