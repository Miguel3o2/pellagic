import test from 'node:test';
import assert from 'node:assert/strict';

// Capture is a browser script, but its parsing helpers are pure. Importing it
// here sets globalThis.PelagicCapture without touching a document.
import '../capture.js';

const capture = globalThis.PelagicCapture;

test('maps the named job boards to their source labels', () => {
  assert.equal(capture.sourceForHost('www.linkedin.com'), 'LINKEDIN');
  assert.equal(capture.sourceForHost('uk.indeed.com'), 'INDEED');
  assert.equal(capture.sourceForHost('www.glassdoor.co.uk'), 'GLASSDOOR');
  assert.equal(capture.sourceForHost('my.jobstreet.com'), 'JOBSTREET');
  assert.equal(capture.sourceForHost('jobstreet.com.my'), 'JOBSTREET');
  assert.equal(capture.sourceForHost('jobs.example.com'), 'CAPTURED');
  assert.equal(capture.sourceForHost(''), 'CAPTURED');
});

test('recognises easy-apply language without treating every apply button as one', () => {
  assert.equal(capture.parseEasyApply('Easy Apply'), true);
  assert.equal(capture.parseEasyApply('Easily apply'), true);
  assert.equal(capture.parseEasyApply('Indeed Apply'), true);
  assert.equal(capture.parseEasyApply('Quick apply'), true);
  assert.equal(capture.parseEasyApply('Apply now'), false);
  assert.equal(capture.parseEasyApply(''), false);
});

test('strips markup and decodes the entities a posting description uses', () => {
  assert.equal(
    capture.stripHtml('<p>Build &amp; ship <strong>search</strong></p><script>x()</script>'),
    'Build & ship search'
  );
  assert.equal(capture.stripHtml(''), '');
});

test('reads a JobPosting JSON-LD node into the import shape', () => {
  const job = capture.fromJsonLd(
    {
      '@type': 'JobPosting',
      title: 'Senior <b>Product Designer</b>',
      hiringOrganization: { name: 'Northstar' },
      jobLocation: {
        address: {
          addressLocality: 'London',
          addressCountry: 'GB',
        },
      },
      description: '<p>Build &amp; ship the design system.</p>',
      datePosted: '2026-11-08T09:00:00Z',
      url: 'https://example.com/jobs/1',
    },
    { easyApply: true, hostname: 'www.linkedin.com', url: 'https://www.linkedin.com/jobs/1' }
  );

  assert.equal(job.jobTitle, 'Senior Product Designer');
  assert.equal(job.company, 'Northstar');
  assert.equal(job.location, 'London, GB');
  assert.equal(job.jobDescription, 'Build & ship the design system.');
  assert.equal(job.postedAt, '2026-11-08');
  assert.equal(job.easyApply, true);
  assert.equal(job.source, 'LINKEDIN');
  assert.equal(job.jobUrl, 'https://example.com/jobs/1');
});

test('normalises the date formats a posting can expose', () => {
  assert.equal(capture.isoDate('2026-11-08T09:00:00Z'), '2026-11-08');
  assert.equal(capture.isoDate('2026-11-08'), '2026-11-08');
  assert.equal(capture.isoDate('not a date'), undefined);
  assert.equal(capture.isoDate(''), undefined);
});
