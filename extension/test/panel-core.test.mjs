import test from 'node:test';
import assert from 'node:assert/strict';

// The panel core is a browser script, but it is deliberately DOM-free at load
// time so the URL and draft rules can be tested without a browser.
import '../panel-core.js';

const core = globalThis.PelagicPanelCore;

test('recognises a single posting on each named job board', () => {
  assert.equal(core.isJobDetailUrl('https://www.linkedin.com/jobs/view/123'), true);
  assert.equal(core.isJobDetailUrl('https://www.linkedin.com/jobs/search/?currentJobId=123'), true);
  assert.equal(core.isJobDetailUrl('https://uk.indeed.com/viewjob?jk=abc'), true);
  assert.equal(core.isJobDetailUrl('https://www.indeed.com/jobs?q=design&vjk=abc'), true);
  assert.equal(core.isJobDetailUrl('https://www.glassdoor.com/job-listing/software-engineer-acme-JV_IC123.htm?jl=456'), true);
  assert.equal(core.isJobDetailUrl('https://www.jobstreet.com/job/12345678'), true);
});

test('does not mistake a search or home page for a posting', () => {
  assert.equal(core.isJobDetailUrl('https://www.linkedin.com/jobs/search/?keywords=design'), false);
  assert.equal(core.isJobDetailUrl('https://www.indeed.com/jobs?q=design'), false);
  assert.equal(core.isJobDetailUrl('https://www.glassdoor.com/Job/london-software-engineer-jobs-SRCH_IL.0,6_IC2671300_KO7,24.htm'), false);
  assert.equal(core.isJobDetailUrl('https://www.jobstreet.com/'), false);
  assert.equal(core.isJobDetailUrl('https://example.com/jobs'), false);
  assert.equal(core.isJobDetailUrl('https://example.com/careers'), false);
});

test('recognises common ATS posting URLs', () => {
  assert.equal(core.isJobDetailUrl('https://boards.greenhouse.io/acme/jobs/123'), true);
  assert.equal(core.isJobDetailUrl('https://jobs.lever.co/acme/123'), true);
  assert.equal(core.isJobDetailUrl('https://jobs.ashbyhq.com/acme/123'), true);
  assert.equal(core.isJobDetailUrl('https://apply.workable.com/acme/j/ABC123'), true);
  assert.equal(core.isJobDetailUrl('https://jobs.smartrecruiters.com/Acme/123456'), true);
  assert.equal(core.isJobDetailUrl('https://acme.myworkdayjobs.com/en-US/External/job/London/123'), true);
  assert.equal(core.isJobDetailUrl('https://jobs.lever.co/acme'), false);
  assert.equal(core.isJobDetailUrl('https://acme.myworkdayjobs.com/External'), false);
});

test('recognises a generic company career posting', () => {
  assert.equal(core.isJobDetailUrl('https://example.com/jobs/senior-designer'), true);
  assert.equal(core.isJobDetailUrl('https://example.com/careers/software-engineer'), true);
  assert.equal(core.isJobDetailUrl('https://example.com/roles/123'), true);
  assert.equal(core.isJobDetailUrl('https://www.monster.com/job-openings/senior-designer-123'), true);
  assert.equal(core.isJobDetailUrl('https://example.com/jobs/search'), false);
  assert.equal(core.isJobDetailUrl('https://example.com/about'), false);
  assert.equal(core.isJobDetailUrl('not a url'), false);
  assert.equal(core.isJobDetailUrl('javascript:alert(1)'), false);
});

test('treats a card click, a posting link, and a posting page as job clicks', () => {
  const card = {
    closest(selector) {
      return selector === core.JOB_CARD_SELECTOR ? {} : null;
    },
  };
  assert.equal(core.isJobClick(card, 'https://example.com/search'), true);

  const link = {
    closest(selector) {
      if (selector === 'a[href]') return { href: 'https://www.linkedin.com/jobs/view/1' };
      return null;
    },
  };
  assert.equal(core.isJobClick(link, 'https://example.com/search'), true);

  const plain = { closest: () => null };
  assert.equal(core.isJobClick(plain, 'https://example.com/search'), false);
  assert.equal(core.isJobClick(plain, 'https://www.linkedin.com/jobs/view/1'), true);
  assert.equal(core.isJobClick(null, 'https://www.linkedin.com/jobs/view/1'), false);
});

test('cleans a captured draft without inventing fields', () => {
  const clean = core.cleanJob({
    jobTitle: '  Senior   Product Designer ',
    company: ' Northstar ',
    location: ' London ',
    jobUrl: 'https://example.com/jobs/1',
    jobDescription: '  Build   the design system. ',
    source: 'linkedin',
    easyApply: 1,
    postedAt: '2026-11-08',
  });

  assert.deepEqual(clean, {
    jobTitle: 'Senior Product Designer',
    company: 'Northstar',
    location: 'London',
    jobUrl: 'https://example.com/jobs/1',
    jobDescription: 'Build the design system.',
    source: 'LINKEDIN',
    easyApply: true,
    postedAt: '2026-11-08',
  });

  assert.equal(core.cleanJob({ jobTitle: 'Designer', postedAt: '2026-11-08T09:00:00Z' }).postedAt, undefined);
  assert.equal(core.cleanJob({}), null);
  assert.equal(core.cleanJob(null), null);
});

test('caps fields at the tracker column limits', () => {
  const clean = core.cleanJob({
    jobTitle: 'T'.repeat(300),
    jobDescription: 'D'.repeat(100_050),
  });
  assert.equal(clean.jobTitle.length, 255);
  assert.equal(clean.jobDescription.length, 100_000);
});

test('rejects a site-name or blank card before it can appear', () => {
  assert.equal(core.isPlausibleJob({ jobTitle: 'LinkedIn' }), false);
  assert.equal(core.isPlausibleJob({ jobTitle: 'Jobs' }), false);
  assert.equal(core.isPlausibleJob({ company: 'Indeed' }), false);
  assert.equal(core.isPlausibleJob({}), false);
  assert.equal(core.isPlausibleJob({ jobTitle: 'Senior Product Designer', company: 'Northstar' }), true);
  assert.equal(core.isPlausibleJob({ company: 'Northstar' }), true);
});

test('keys a role by URL first and by title plus company otherwise', () => {
  assert.equal(
    core.jobKey({ jobTitle: 'Designer', company: 'Northstar', jobUrl: 'https://example.com/jobs/1' }),
    'https://example.com/jobs/1'
  );
  assert.equal(core.jobKey({ jobTitle: 'Designer', company: 'Northstar' }), 'Designer|Northstar');
  assert.equal(core.jobKey({}), '');
});

test('labels the sources the panel can show', () => {
  assert.equal(core.sourceLabel('LINKEDIN'), 'LinkedIn');
  assert.equal(core.sourceLabel('INDEED'), 'Indeed');
  assert.equal(core.sourceLabel('GLASSDOOR'), 'Glassdoor');
  assert.equal(core.sourceLabel('JOBSTREET'), 'JobStreet');
  assert.equal(core.sourceLabel('CAPTURED'), 'Captured');
  assert.equal(core.sourceLabel('CAPTURED', 'boards.greenhouse.io'), 'Company site');
  assert.equal(core.sourceLabel('CAPTURED', 'www.monster.com'), 'Job board');
  assert.equal(core.sourceLabel(''), 'Captured');
});

test('knows which hosts get the automatic content script', () => {
  assert.equal(core.isSupportedHost('www.linkedin.com'), true);
  assert.equal(core.isSupportedHost('uk.indeed.co.uk'), true);
  assert.equal(core.isSupportedHost('www.glassdoor.ca'), true);
  assert.equal(core.isSupportedHost('my.jobstreet.com'), true);
  assert.equal(core.isSupportedHost('boards.greenhouse.io'), true);
  assert.equal(core.isSupportedHost('jobs.lever.co'), true);
  assert.equal(core.isSupportedHost('example.com'), false);
  assert.equal(core.isSupportedHost(''), false);
});
