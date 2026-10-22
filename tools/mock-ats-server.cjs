'use strict';

/**
 * A stand-in for an employer's application form.
 *
 * It exists so the filler can be exercised in a real DOM without a real
 * employer, an account, or a plan. It is not part of the product and is never
 * imported by the application.
 *
 *   node tools/mock-ats-server.cjs
 *
 * Then open:
 *   http://localhost:5199/            links to each case
 *   http://localhost:5199/form        a clean, fillable form
 *   http://localhost:5199/form?harness=1   runs the filler in the page
 *   http://localhost:5199/form?captcha=1   should block on a CAPTCHA
 *   http://localhost:5199/form?unknown=1   should block on an unknown required answer
 *   http://localhost:5199/form?consent=1   should block on a consent checkbox
 *   http://localhost:5199/form?multistep=1 should block on a "Continue" step
 *
 * `/filler.js` is served from `extension/filler.js`, so the harness always runs
 * the current file rather than a copy.
 */

const http = require('node:http');
const fs = require('node:fs');
const path = require('node:path');

const PORT = Number(process.env.MOCK_ATS_PORT || 5199);
const FILLER_PATH = path.join(__dirname, '..', 'extension', 'filler.js');

const SAMPLE_PROFILE = {
  firstName: 'Priya',
  lastName: 'Raman',
  email: 'priya.raman@example.com',
  phone: '+41 79 555 01 23',
  location: 'Zürich, Switzerland',
  linkedinUrl: 'https://linkedin.com/in/priyaraman',
  githubUrl: 'https://github.com/priyaraman',
  websiteUrl: '',
  salaryExpectation: 'CHF 165,000',
  noticePeriod: '3 months',
  heardAboutUs: 'LinkedIn',
  workAuthorized: 'YES',
  requiresSponsorship: 'NO',
};

const SAMPLE_PACKET = {
  jobTitle: 'Senior Data Engineer',
  company: 'Northwind',
  location: 'Zürich',
  coverLetter:
    'Dear hiring team,\n\nI build the pipelines that make analytics trustworthy, and your ' +
    'streaming work is the kind of problem I want next. I would welcome the chance to ' +
    'talk about it.\n\nPriya Raman',
};

function escapeHtml(value) {
  return String(value)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

function formPage(search) {
  const captcha = search.get('captcha') === '1';
  const unknown = search.get('unknown') === '1';
  const consent = search.get('consent') === '1';
  const multistep = search.get('multistep') === '1';
  const harness = search.get('harness') === '1';

  const captchaBlock = captcha
    ? '<div class="g-recaptcha" data-sitekey="mock-site-key">Mock reCAPTCHA</div>'
    : '';
  const unknownBlock = unknown
    ? `<label class="field" for="colour">What is your favourite colour? <span class="req">*</span>
         <input id="colour" name="colour" type="text" required autocomplete="off" />
       </label>`
    : '';
  const consentBlock = consent
    ? `<label class="consent"><input type="checkbox" name="consent" required /> I agree to the privacy policy <span class="req">*</span></label>`
    : '';
  const submitBlock = multistep
    ? '<button class="btn" type="button">Continue</button>'
    : '<button class="btn" type="submit">Submit application</button>';

  const harnessBlock = harness
    ? `<section class="harness">
         <div class="harness-head">
           <strong>Harness</strong>
           <button class="btn small" type="button" id="run">Run the filler</button>
         </div>
         <p class="hint">The filler runs with a sample profile and a one-line fake PDF. It will click the real submit button when every required answer is known.</p>
         <pre id="result" aria-live="polite">Not run yet.</pre>
       </section>
       <script src="/filler.js"></script>
       <script>
         const SAMPLE_PROFILE = ${JSON.stringify(SAMPLE_PROFILE)};
         const SAMPLE_PACKET = ${JSON.stringify(SAMPLE_PACKET)};
         document.getElementById('run').addEventListener('click', async () => {
           const result = document.getElementById('result');
           result.textContent = 'Running…';
           try {
             const outcome = await globalThis.PelagicFiller.run({
               packet: SAMPLE_PACKET,
               profile: SAMPLE_PROFILE,
               resumeBase64: 'JVBERi0xLjQK',
               resumeName: 'priya-raman.pdf'
             });
             result.textContent = JSON.stringify(outcome, null, 2);
           } catch (error) {
             result.textContent = 'The filler threw: ' + error.message;
           }
         });
       </script>`
    : '';

  return `<!doctype html>
<html lang="en">
  <head>
    <meta charset="utf-8" />
    <meta name="viewport" content="width=device-width, initial-scale=1" />
    <title>Northwind — Senior Data Engineer</title>
    <style>
      :root { color-scheme: light; }
      * { box-sizing: border-box; }
      body { margin: 0; background: #f3f1ec; color: #17242b; font: 15px/1.5 system-ui, -apple-system, 'Segoe UI', sans-serif; }
      header { background: #14232c; color: #f4f1ea; padding: 18px 0; }
      .wrap { width: min(720px, calc(100% - 40px)); margin: 0 auto; }
      header strong { font-size: 17px; letter-spacing: -0.01em; }
      header span { color: #a9bcc6; margin-left: 10px; font-size: 13px; }
      h1 { font-size: 26px; line-height: 1.15; letter-spacing: -0.02em; margin: 28px 0 4px; }
      .sub { color: #526a77; margin: 0 0 22px; }
      form, .harness { background: #fff; border: 1px solid rgba(23,36,43,.14); border-radius: 8px; padding: 22px; }
      .grid { display: grid; grid-template-columns: 1fr 1fr; gap: 14px; }
      .field { display: block; margin: 0 0 14px; }
      .field > span, .field { font-weight: 600; font-size: 13px; }
      .field input, .field select, .field textarea {
        display: block; width: 100%; margin-top: 5px; padding: 9px 10px;
        border: 1px solid #b9c6cc; border-radius: 5px; background: #fbfcfd;
        font: 400 14px/1.4 system-ui, sans-serif; color: #17242b;
      }
      .field textarea { min-height: 120px; resize: vertical; }
      .req { color: #b4533a; }
      .consent { display: flex; gap: 8px; align-items: flex-start; margin: 6px 0 16px; font-size: 13px; }
      .consent input { margin-top: 3px; }
      .btn { border: 1px solid #14232c; border-radius: 5px; background: #14232c; color: #fff; padding: 9px 16px; font: 600 14px system-ui, sans-serif; cursor: pointer; }
      .btn.small { padding: 5px 10px; font-size: 12px; }
      .g-recaptcha { margin: 10px 0 16px; padding: 14px; border: 1px dashed #b4533a; background: #fff4f1; color: #8a3b28; font-weight: 600; }
      .harness { margin-top: 20px; border-color: #8ab6c4; }
      .harness-head { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
      .hint { color: #526a77; font-size: 13px; margin: 8px 0; }
      pre { margin: 0; padding: 12px; background: #f3f1ec; border: 1px solid #d7ded9; border-radius: 5px; white-space: pre-wrap; font: 12px/1.5 ui-monospace, monospace; }
      .confirmation { background: #eaf5ee; border: 1px solid #b7d8c2; border-radius: 8px; padding: 26px; }
      .confirmation h2 { margin: 0 0 6px; font-size: 20px; }
      .newsletter { margin-top: 20px; background: #eef2f1; border-style: dashed; }
      .newsletter strong { display: block; margin-bottom: 10px; font-size: 13px; }
      footer { color: #6b7f89; font-size: 12px; padding: 24px 0 40px; }
      [hidden] { display: none !important; }
    </style>
  </head>
  <body>
    <header>
      <div class="wrap"><strong>Northwind</strong><span>Careers</span></div>
    </header>
    <main class="wrap">
      <h1>Senior Data Engineer</h1>
      <p class="sub">Zürich · Full time · Applications close in three weeks</p>

      <form id="application" novalidate>
        <div class="grid">
          <label class="field" for="first-name">First name <span class="req">*</span>
            <input id="first-name" name="first_name" type="text" required autocomplete="given-name" />
          </label>
          <label class="field" for="last-name">Last name <span class="req">*</span>
            <input id="last-name" name="last_name" type="text" required autocomplete="family-name" />
          </label>
        </div>

        <div class="grid">
          <label class="field" for="email">Email address <span class="req">*</span>
            <input id="email" name="email" type="email" required autocomplete="email" />
          </label>
          <label class="field" for="phone">Phone number <span class="req">*</span>
            <input id="phone" name="phone" type="tel" required autocomplete="tel" />
          </label>
        </div>

        <label class="field" for="location">Current location <span class="req">*</span>
          <input id="location" name="location" type="text" required autocomplete="address-level2" />
        </label>

        <div class="grid">
          <label class="field" for="linkedin">LinkedIn profile
            <input id="linkedin" name="linkedin" type="url" autocomplete="url" />
          </label>
          <label class="field" for="github">GitHub
            <input id="github" name="github" type="url" />
          </label>
        </div>

        <label class="field" for="website">Portfolio or personal website
          <input id="website" name="website" type="url" />
        </label>

        <div class="grid">
          <label class="field" for="authorized">Are you legally authorized to work here? <span class="req">*</span>
            <select id="authorized" name="authorized" required>
              <option value="">Select an answer</option>
              <option value="yes">Yes</option>
              <option value="no">No</option>
              <option value="prefer">Prefer not to say</option>
            </select>
          </label>
          <label class="field" for="sponsorship">Will you require sponsorship? <span class="req">*</span>
            <select id="sponsorship" name="sponsorship" required>
              <option value="">Select an answer</option>
              <option value="yes">Yes</option>
              <option value="no">No</option>
              <option value="prefer">Prefer not to say</option>
            </select>
          </label>
        </div>

        <div class="grid">
          <label class="field" for="salary">Expected salary
            <input id="salary" name="salary" type="text" />
          </label>
          <label class="field" for="notice">Notice period
            <input id="notice" name="notice" type="text" />
          </label>
        </div>

        <label class="field" for="heard">How did you hear about us? <span class="req">*</span>
          <select id="heard" name="heard" required>
            <option value="">Select an answer</option>
            <option value="linkedin">LinkedIn</option>
            <option value="website">Company website</option>
            <option value="referral">A referral</option>
            <option value="other">Other</option>
          </select>
        </label>

        <label class="field" for="resume">Resume / CV <span class="req">*</span>
          <input id="resume" name="resume" type="file" accept=".pdf,.doc,.docx" required />
        </label>

        <label class="field" for="cover">Cover letter
          <textarea id="cover" name="cover" rows="6"></textarea>
        </label>

        ${unknownBlock}
        ${consentBlock}
        ${captchaBlock}
        ${submitBlock}
      </form>

      <section class="confirmation" id="confirmation" hidden>
        <h2>Thank you for applying.</h2>
        <p>We have received your application and will be in touch.</p>
      </section>

      <!-- A distractor: a footer signup with a required field the filler cannot
           answer. Filling the whole page would block on "Company"; the filler
           must stay inside the application form. -->
      <form class="newsletter" id="newsletter">
        <strong>Job alerts</strong>
        <label class="field" for="newsletter-email">Email address <span class="req">*</span>
          <input id="newsletter-email" name="newsletter_email" type="email" required />
        </label>
        <label class="field" for="newsletter-company">Company <span class="req">*</span>
          <input id="newsletter-company" name="newsletter_company" type="text" required />
        </label>
        <button class="btn small" type="submit">Subscribe</button>
      </form>

      ${harnessBlock}
      <footer>Mock employer. No data leaves this page.</footer>
    </main>
    <script>
      document.getElementById('application').addEventListener('submit', (event) => {
        event.preventDefault();
        document.getElementById('application').hidden = true;
        document.getElementById('confirmation').hidden = false;
        document.getElementById('confirmation').scrollIntoView({ block: 'center' });
      });
    </script>
  </body>
</html>`;
}

function indexPage() {
  const cases = [
    ['/form', 'A clean form. Fill it by hand, or add ?harness=1 to run the filler.'],
    ['/form?harness=1', 'The filler with a sample profile; it should submit and show a confirmation.'],
    ['/form?captcha=1', 'A visible CAPTCHA widget. The filler should block and report it.'],
    ['/form?unknown=1', 'An extra required question the profile cannot answer. It should block.'],
    ['/form?consent=1', 'A required consent checkbox. It should block rather than tick it.'],
    ['/form?multistep=1', 'Only a Continue button. It should block as a multi-step form.'],
    ['/search', 'A job search box. It must not be mistaken for an application form.'],
  ];
  return `<!doctype html>
<html lang="en">
  <head>
    <meta charset="utf-8" />
    <meta name="viewport" content="width=device-width, initial-scale=1" />
    <title>Mock ATS</title>
    <style>
      body { margin: 0; background: #f3f1ec; color: #17242b; font: 15px/1.6 system-ui, sans-serif; }
      .wrap { width: min(680px, calc(100% - 40px)); margin: 40px auto; }
      h1 { font-size: 24px; letter-spacing: -0.02em; }
      p { color: #526a77; }
      ul { padding: 0; list-style: none; }
      li { padding: 12px 0; border-top: 1px solid rgba(23,36,43,.14); }
      a { color: #0f6280; }
      code { font-family: ui-monospace, monospace; font-size: 13px; }
    </style>
  </head>
  <body>
    <div class="wrap">
      <h1>Mock ATS</h1>
      <p>For checking the extension's filler in a real DOM. Nothing here is part of Pelagic.</p>
      <ul>
        ${cases.map(([href, text]) => `<li><a href="${escapeHtml(href)}"><code>${escapeHtml(href)}</code></a><br />${escapeHtml(text)}</li>`).join('')}
      </ul>
    </div>
  </body>
</html>`;
}

function searchPage() {
  return `<!doctype html>
<html lang="en">
  <head>
    <meta charset="utf-8" />
    <meta name="viewport" content="width=device-width, initial-scale=1" />
    <title>Northwind — Search jobs</title>
    <style>
      body { margin: 0; background: #f3f1ec; color: #17242b; font: 15px/1.5 system-ui, sans-serif; }
      .wrap { width: min(680px, calc(100% - 40px)); margin: 40px auto; }
      h1 { font-size: 24px; }
      form { background: #fff; border: 1px solid rgba(23,36,43,.14); border-radius: 8px; padding: 20px; }
      label { display: block; margin-bottom: 12px; font-weight: 600; font-size: 13px; }
      input { display: block; width: 100%; margin-top: 4px; padding: 9px 10px; border: 1px solid #b9c6cc; border-radius: 5px; }
      button { border: 1px solid #14232c; border-radius: 5px; background: #14232c; color: #fff; padding: 9px 16px; font-weight: 600; }
    </style>
  </head>
  <body>
    <div class="wrap">
      <h1>Search jobs at Northwind</h1>
      <form>
        <label for="keyword">Keyword
          <input id="keyword" name="keyword" type="text" />
        </label>
        <label for="search-location">Location
          <input id="search-location" name="location" type="text" />
        </label>
        <button type="submit">Search jobs</button>
      </form>
    </div>
    <script src="/filler.js"></script>
  </body>
</html>`;
}

const server = http.createServer((request, response) => {
  const url = new URL(request.url, `http://localhost:${PORT}`);

  if (url.pathname === '/filler.js') {
    try {
      const source = fs.readFileSync(FILLER_PATH, 'utf8');
      response.writeHead(200, { 'Content-Type': 'text/javascript; charset=utf-8', 'Cache-Control': 'no-store' });
      response.end(source);
    } catch (error) {
      response.writeHead(500, { 'Content-Type': 'text/plain; charset=utf-8' });
      response.end('Could not read extension/filler.js: ' + error.message);
    }
    return;
  }

  if (url.pathname === '/health') {
    response.writeHead(200, { 'Content-Type': 'application/json' });
    response.end(JSON.stringify({ ok: true }));
    return;
  }

  if (url.pathname === '/') {
    response.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
    response.end(indexPage());
    return;
  }

  if (url.pathname === '/form') {
    response.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8', 'Cache-Control': 'no-store' });
    response.end(formPage(url.searchParams));
    return;
  }

  if (url.pathname === '/search') {
    response.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8', 'Cache-Control': 'no-store' });
    response.end(searchPage());
    return;
  }

  response.writeHead(404, { 'Content-Type': 'text/plain; charset=utf-8' });
  response.end('Not found');
});

server.listen(PORT, '127.0.0.1', () => {
  console.log(`Mock ATS on http://localhost:${PORT}/`);
  console.log(`Harness:   http://localhost:${PORT}/form?harness=1`);
});
