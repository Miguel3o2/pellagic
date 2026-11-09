/**
 * The form filler.
 *
 * This file is injected into the employer's page by the service worker. It runs
 * in the extension's isolated world, so it can read and write the DOM but cannot
 * be reached by the page's own scripts.
 *
 * Two rules shape everything here:
 *
 *   1. It only repeats answers the customer wrote down. `ApplicationProfile` is
 *      the source of every value, and a missing value is left missing.
 *   2. It stops rather than guesses. A required field it cannot classify, an
 *      unanswered required question, a CAPTCHA, or a consent checkbox all end the
 *      attempt as `blocked` — the tab is brought forward for the person.
 *
 * The matching logic is separated from the DOM plumbing (`classifySignals` and
 * `chooseOption`) so it can be tested without a browser. See
 * `extension/test/filler.test.cjs`.
 */
(() => {
  'use strict';

  const SENSITIVE = /(\bgender\b|\brace\b|\bethnic|\bveteran\b|\bdisabilit|\bsexual orientation\b|\bpronoun|salary history|current salary|current compensation)/;
  const SENSITIVE_QUESTION = /(\bgender\b|\bsex\b|\brace\b|\bethnic|\bveteran\b|\bdisabilit|\bsexual orientation\b|\bpronoun|\breligion\b|\bage\b|date of birth|\bmarital\b|\bpregnan|\bfamily\b|\bmedical\b|\bgenetic\b|\bcitizenship\b|national origin|salary history|current salary|current compensation|\bcriminal\b|\bconviction\b)/;
  const LEGAL_QUESTION = /(\bi\s+(certify|attest|acknowledge|consent|authorize|authorise|agree|understand)\b|\bby\s+(checking|signing|submitting)\b|\b(certify|attest|acknowledge|consent|authorize|authorise)\b|terms and conditions|privacy policy|background check|drug test|e.?verify|declaration)/;
  const FREE_TEXT_QUESTION = /(\bwhy\b|\bdescribe\b|\btell us\b|\bexplain\b|\bwhat\b|\bhow\b|project|experience|strength|weakness|goal|team|anything else|additional information|cover letter|note to the hiring)/;
  const FULL_NAME = /(full.?name|your.?name|candidate.?name|^name$|\| name)/;
  const NOT_A_PERSON_NAME = /(company|employer|organization|organisation|school|university|reference|recruiter|manager)/;

  function norm(value) {
    return String(value == null ? '' : value)
      .toLowerCase()
      .replace(/[\u2018\u2019']/g, '')
      .replace(/[^a-z0-9]+/g, ' ')
      .trim();
  }

  /**
   * The pure half of field matching. `text` is everything the DOM could say
   * about a control: label, name, id, placeholder, autocomplete.
   *
   * Returns a semantic key, `sensitive`, or null. Null means "not mine to fill",
   * and it is a normal answer — the field is simply left alone.
   */
  function classifySignals(text) {
    const s = norm(text);
    if (!s) {
      return null;
    }
    if (SENSITIVE.test(s)) {
      return 'sensitive';
    }
    if (/(cover.?letter|why (do )?you want|why are you interested|interest in (this|the) (role|position|company)|additional information|anything else you|note to the hiring)/.test(s)) {
      return 'coverLetter';
    }
    if (/(e.?mail)/.test(s)) {
      return 'email';
    }
    if (/(first.?name|given.?name|forename|\bfname\b)/.test(s)) {
      return 'firstName';
    }
    if (/(last.?name|family.?name|surname|\blname\b)/.test(s)) {
      return 'lastName';
    }
    if (FULL_NAME.test(s) && !NOT_A_PERSON_NAME.test(s)) {
      return 'fullName';
    }
    if (/(phone|mobile|telephone|\btel\b)/.test(s)) {
      return 'phone';
    }
    if (/linkedin/.test(s)) {
      return 'linkedin';
    }
    if (/github/.test(s)) {
      return 'github';
    }
    if (/(website|portfolio|personal (site|page)|homepage)/.test(s) && !NOT_A_PERSON_NAME.test(s)) {
      return 'website';
    }
    if (/(salary|compensation|expected (pay|salary)|desired (pay|salary)|pay expectation)/.test(s)) {
      return 'salary';
    }
    if (/(notice period|\bnotice\b|available start|start date|when can you start|earliest start)/.test(s)) {
      return 'notice';
    }
    if (/(how did you hear|where did you (hear|find)|referral source|source of application)/.test(s)) {
      return 'heard';
    }
    if (/(authoriz|authoris|eligible to work|right to work|legally (able|allowed|permitted) to work)/.test(s)) {
      return 'workAuthorized';
    }
    if (/\bsponsor/.test(s)) {
      return 'sponsorship';
    }
    if (/(current (location|city)|where (are you|do you) (based|live)|\bcity\b|\blocation\b)/.test(s)) {
      return 'location';
    }
    return null;
  }

  /**
   * The question kind the review screen and the filler agree on.
   *
   * <p>Legal is checked before sensitive because a consent checkbox often
   * mentions a background check, and the checkbox itself must never be clicked.
   * Sensitive is checked before the profile keys because "current salary" is a
   * salary field but is not the customer's stated expectation.
   */
  function questionKind(text, inputType, options) {
    const s = norm(text);
    if (!s) {
      return 'UNKNOWN';
    }
    if (LEGAL_QUESTION.test(s)) {
      return 'LEGAL_ATTESTATION';
    }
    if (SENSITIVE_QUESTION.test(s)) {
      return 'SENSITIVE';
    }
    const type = String(inputType || '').toLowerCase();
    if (type === 'file') {
      return 'FILE_UPLOAD';
    }
    const key = classifySignals(text);
    if (key === 'salary' || key === 'notice' || key === 'workAuthorized' || key === 'sponsorship') {
      return 'ELIGIBILITY';
    }
    if (key && key !== 'sensitive' && key !== 'coverLetter') {
      return 'PROFILE_FACT';
    }
    if (type === 'textarea' || type === 'contenteditable' || FREE_TEXT_QUESTION.test(s)) {
      return 'FREE_TEXT';
    }
    return 'UNKNOWN';
  }

  /**
   * Turns the visible controls into a list of questions.
   *
   * <p>The pure tests pass strings or plain descriptors. The browser passes
   * descriptors that carry the element, so the same matching rules drive the
   * actual fill. A descriptor is never interpreted as an instruction; it is
   * only a label to match against the frozen packet.
   */
  function extractQuestions(fields) {
    const list = Array.isArray(fields) ? fields : [];
    const questions = [];
    const seen = new Set();
    for (const field of list) {
      const descriptor = typeof field === 'string' ? { text: field } : (field || {});
      const label = String(descriptor.label || descriptor.text || '').replace(/\s+/g, ' ').trim();
      const signals = [
        label,
        descriptor.name,
        descriptor.id,
        descriptor.placeholder,
        descriptor.ariaLabel,
        descriptor.autocomplete,
      ].filter(Boolean).join(' | ');
      const normalized = norm(signals);
      if (!normalized || seen.has(normalized)) {
        continue;
      }
      seen.add(normalized);
      const kind = questionKind(signals, descriptor.inputType, descriptor.options);
      questions.push({
        text: label || String(signals).trim(),
        normalized,
        kind,
        required: Boolean(descriptor.required),
        element: descriptor.element || null,
        inputType: descriptor.inputType || null,
        options: descriptor.options || [],
      });
    }
    return questions;
  }

  function answerKind(answer) {
    if (!answer) {
      return 'UNKNOWN';
    }
    if (answer.questionKind) {
      return String(answer.questionKind).toUpperCase();
    }
    return questionKind(answer.question, null, []);
  }

  function isSensitiveAnswer(answer) {
    return answerKind(answer) === 'SENSITIVE';
  }

  function isLegalAnswer(answer) {
    return answerKind(answer) === 'LEGAL_ATTESTATION';
  }

  /**
   * A legacy answer had no confirmation field; it was written by the customer,
   * so it counts as confirmed. New answers carry an explicit false until the
   * review screen flips it.
   */
  function isConfirmed(answer) {
    return Boolean(answer) && answer.explicitlyConfirmed !== false;
  }

  function tokens(value) {
    return new Set(norm(value).split(' ').filter((token) => token.length > 2));
  }

  function overlap(a, b) {
    const left = tokens(a);
    const right = tokens(b);
    if (!left.size || !right.size) {
      return 0;
    }
    let shared = 0;
    for (const token of left) {
      if (right.has(token)) {
        shared += 1;
      }
    }
    return shared / Math.min(left.size, right.size);
  }

  /**
   * Finds the frozen answer for a visible question.
   *
   * <p>Exact wording first, then a containment check for a label the form
   * wrapped differently, then a token overlap for light paraphrasing. The
   * overlap floor is high on purpose: a wrong answer is worse than a blocked
   * form.
   */
  function matchAnswer(question, answers) {
    const list = Array.isArray(answers) ? answers.filter(Boolean) : [];
    const wanted = norm(question);
    if (!wanted) {
      return null;
    }
    const exact = list.find((answer) => norm(answer.question) === wanted);
    if (exact) {
      return exact;
    }
    const contained = list.find((answer) => {
      const text = norm(answer.question);
      return text.length >= 8 && wanted.length >= 8 && (text.includes(wanted) || wanted.includes(text));
    });
    if (contained) {
      return contained;
    }
    let best = null;
    let bestScore = 0;
    for (const answer of list) {
      const score = overlap(question, answer.question);
      if (score > bestScore) {
        best = answer;
        bestScore = score;
      }
    }
    return bestScore >= 0.6 ? best : null;
  }

  function preference(value) {
    switch (String(value || '').toUpperCase()) {
      case 'YES':
        return 'Yes';
      case 'NO':
        return 'No';
      case 'PREFER_NOT_TO_SAY':
        return 'Prefer not to say';
      default:
        return null;
    }
  }

  function valueFor(key, context) {
    const profile = context.profile || {};
    const packet = context.packet || {};
    switch (key) {
      case 'email':
        return profile.email;
      case 'firstName':
        return profile.firstName;
      case 'lastName':
        return profile.lastName;
      case 'fullName':
        return [profile.firstName, profile.lastName].filter(Boolean).join(' ');
      case 'phone':
        return profile.phone;
      case 'location':
        return profile.location;
      case 'linkedin':
        return profile.linkedinUrl;
      case 'github':
        return profile.githubUrl;
      case 'website':
        return profile.websiteUrl;
      case 'salary':
        return profile.salaryExpectation;
      case 'notice':
        return profile.noticePeriod;
      case 'heard':
        return profile.heardAboutUs;
      case 'workAuthorized':
        return preference(profile.workAuthorized);
      case 'sponsorship':
        return preference(profile.requiresSponsorship);
      case 'coverLetter':
        return packet.coverLetter;
      default:
        return null;
    }
  }

  /**
   * Picks the option that says what the customer said. Exact first, then prefix,
   * then a longer phrase containing it. A three-character floor keeps "No" from
   * matching "None of the above" by accident.
   */
  function chooseOption(options, value) {
    const wanted = norm(value);
    if (!wanted) {
      return null;
    }
    const normalised = options.map((option) => ({
      option,
      text: norm(option.text),
      value: norm(option.value),
    }));
    const escaped = wanted.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
    const startsWord = new RegExp('^' + escaped + '(?![a-z0-9])');
    const chosen =
      normalised.find((entry) => entry.text === wanted || entry.value === wanted) ||
      normalised.find((entry) => startsWord.test(entry.text) || startsWord.test(entry.value)) ||
      normalised.find((entry) => entry.text.startsWith(wanted) && entry.text.length - wanted.length <= 12) ||
      normalised.find((entry) => wanted.length >= 3 && entry.text.includes(wanted)) ||
      null;
    return chosen ? chosen.option : null;
  }

  /* ------------------------------------------------------------------ DOM */

  function visible(el) {
    if (!el) {
      return false;
    }
    if (el.disabled || el.type === 'hidden' || el.hidden) {
      return false;
    }
    const view = el.ownerDocument.defaultView;
    if (!view) {
      return false;
    }
    const style = view.getComputedStyle(el);
    if (style.display === 'none' || style.visibility === 'hidden' || style.opacity === '0') {
      return false;
    }
    const rect = el.getBoundingClientRect();
    if (rect.width === 0 && rect.height === 0) {
      return false;
    }
    return true;
  }

  function escapeId(id) {
    if (typeof CSS !== 'undefined' && CSS.escape) {
      return CSS.escape(id);
    }
    return String(id).replace(/([^a-zA-Z0-9_-])/g, '\\$1');
  }

  /**
   * The text of a label, without the control it labels.
   *
   * A wrapping label's innerText includes the control's own options — the
   * "How did you hear about us?" select contains an option called "LinkedIn",
   * which would otherwise classify the question as the LinkedIn field. Cloning
   * and removing the controls leaves only the words the form is asking.
   */
  function textWithoutControls(node) {
    const clone = node.cloneNode(true);
    for (const control of clone.querySelectorAll('input, select, textarea, button')) {
      control.remove();
    }
    return clone.textContent || '';
  }

  function directLabel(el) {
    const parts = [];
    if (el.labels) {
      for (const label of el.labels) {
        parts.push(textWithoutControls(label));
      }
    }
    const id = el.getAttribute('id');
    if (id) {
      const explicit = el.ownerDocument.querySelector('label[for="' + escapeId(id) + '"]');
      if (explicit) {
        parts.push(textWithoutControls(explicit));
      }
    }
    const labelledBy = el.getAttribute('aria-labelledby');
    if (labelledBy) {
      for (const other of labelledBy.split(/\s+/)) {
        const node = el.ownerDocument.getElementById(other);
        if (node) {
          parts.push(textWithoutControls(node));
        }
      }
    }
    const seen = new Set();
    const unique = [];
    for (const part of parts) {
      const clean = String(part).replace(/\s+/g, ' ').trim();
      if (clean && !seen.has(clean)) {
        seen.add(clean);
        unique.push(clean);
      }
    }
    return unique.join(' ').trim();
  }

  /**
   * The question a radio or checkbox group is answering, which is usually in a
   * fieldset legend rather than in each option's own label.
   */
  function groupLabel(el) {
    if (!el || (el.type !== 'radio' && el.type !== 'checkbox')) {
      return '';
    }
    const fieldset = el.closest ? el.closest('fieldset') : null;
    if (fieldset) {
      const legend = fieldset.querySelector('legend');
      if (legend) {
        return textWithoutControls(legend).replace(/\s+/g, ' ').trim();
      }
    }
    const group = el.closest ? el.closest('[role="radiogroup"], [role="group"]') : null;
    if (group) {
      const labelledBy = group.getAttribute('aria-labelledby');
      if (labelledBy) {
        const parts = [];
        for (const id of labelledBy.split(/\s+/)) {
          const node = el.ownerDocument.getElementById(id);
          if (node) {
            parts.push(textWithoutControls(node));
          }
        }
        if (parts.length) {
          return parts.join(' ').replace(/\s+/g, ' ').trim();
        }
      }
      const aria = group.getAttribute('aria-label');
      if (aria) {
        return aria;
      }
    }
    return '';
  }

  function nearbyText(el) {
    let node = el.parentElement;
    for (let depth = 0; node && depth < 3; depth += 1, node = node.parentElement) {
      const direct = Array.from(node.childNodes)
        .filter((child) => child.nodeType === 3)
        .map((child) => child.textContent)
        .join(' ')
        .trim();
      if (direct && direct.length <= 160) {
        return direct;
      }
    }
    return '';
  }

  function classify(el) {
    if (el.type === 'file') {
      return 'resume';
    }
    const label = directLabel(el);
    const parts = [
      label,
      el.getAttribute('name'),
      el.getAttribute('id'),
      el.getAttribute('placeholder'),
      el.getAttribute('aria-label'),
      el.getAttribute('autocomplete'),
    ];
    if (!label) {
      parts.push(nearbyText(el));
    }
    return classifySignals(parts.filter(Boolean).join(' | '));
  }

  function isRequired(el) {
    if (el.required || el.getAttribute('aria-required') === 'true') {
      return true;
    }
    // A star in the field's own label, not in a form-wide legend.
    return /\*/.test(directLabel(el));
  }

  function labelOf(el) {
    const text = directLabel(el) || el.getAttribute('placeholder') || el.getAttribute('name') || el.getAttribute('id') || 'a required field';
    const clean = String(text).replace(/[*:]/g, ' ').replace(/\s+/g, ' ').trim();
    return clean.length > 80 ? clean.slice(0, 77) + '…' : clean;
  }

  function hasValue(el) {
    if (el.tagName === 'SELECT') {
      return Boolean(el.value);
    }
    if (el.type === 'file') {
      return Boolean(el.files && el.files.length);
    }
    return String(el.value || '').trim().length > 0;
  }

  function setNativeValue(el, value) {
    const view = el.ownerDocument.defaultView;
    const proto = el.tagName === 'TEXTAREA' ? view.HTMLTextAreaElement.prototype : view.HTMLInputElement.prototype;
    const setter = Object.getOwnPropertyDescriptor(proto, 'value').set;
    setter.call(el, value);
    el.dispatchEvent(new view.Event('input', { bubbles: true }));
    el.dispatchEvent(new view.Event('change', { bubbles: true }));
  }

  function fillText(el, value) {
    setNativeValue(el, value);
    return true;
  }

  function fillSelect(el, value) {
    const options = Array.from(el.options).map((option) => ({
      option,
      text: option.textContent || '',
      value: option.value || '',
    }));
    const chosen = chooseOption(options, value);
    if (!chosen) {
      return false;
    }
    el.value = chosen.value;
    el.dispatchEvent(new el.ownerDocument.defaultView.Event('change', { bubbles: true }));
    return true;
  }

  function fillChoice(el, value) {
    // A checkbox is never clicked automatically. That is the legal-attestation
    // rule, and it is also the safe default for a sensitive self-identification
    // box. A required one is reported by requiredMissing instead.
    if (!el || el.type === 'checkbox') {
      return false;
    }
    if (el.type !== 'radio') {
      return false;
    }
    const name = el.getAttribute('name') || '';
    const group = name
      ? Array.from(el.ownerDocument.querySelectorAll('input[type="radio"][name="' + escapeId(name) + '"]'))
      : [el];
    const options = group.map((radio) => ({
      option: radio,
      text: labelOf(radio) || radio.value || '',
      value: radio.value || '',
    }));
    const chosen = chooseOption(options, value);
    if (!chosen) {
      return false;
    }
    chosen.checked = true;
    chosen.dispatchEvent(new el.ownerDocument.defaultView.Event('change', { bubbles: true }));
    return true;
  }

  function base64Bytes(base64) {
    const binary = atob(base64);
    const bytes = new Uint8Array(binary.length);
    for (let index = 0; index < binary.length; index += 1) {
      bytes[index] = binary.charCodeAt(index);
    }
    return bytes;
  }

  function attachFile(el, base64, name) {
    const bytes = base64Bytes(base64);
    const file = new File([bytes], name || 'resume.pdf', { type: 'application/pdf' });
    const transfer = new DataTransfer();
    transfer.items.add(file);
    el.files = transfer.files;
    el.dispatchEvent(new el.ownerDocument.defaultView.Event('change', { bubbles: true }));
    return true;
  }

  function controls(root) {
    const scope = root || document;
    return Array.from(scope.querySelectorAll('input, select, textarea')).filter((el) => {
      if (el.tagName === 'INPUT') {
        const type = String(el.type || 'text').toLowerCase();
        if (['hidden', 'submit', 'button', 'reset', 'image', 'checkbox', 'radio', 'range', 'color'].includes(type)) {
          return false;
        }
        // A file input is commonly hidden behind a styled button; it is still
        // the control that receives the file.
        return type === 'file' ? !el.disabled : visible(el);
      }
      return visible(el);
    });
  }

  function requiredMissing(root) {
    const scope = root || document;
    const missing = [];
    const seenRadioGroups = new Set();
    for (const el of scope.querySelectorAll('input, select, textarea')) {
      if (!isRequired(el) || el.type === 'hidden') {
        continue;
      }
      if (el.type !== 'file' && !visible(el)) {
        continue;
      }
      if (el.type === 'radio') {
        const name = el.getAttribute('name') || '';
        if (seenRadioGroups.has(name)) {
          continue;
        }
        seenRadioGroups.add(name);
        const group = name
          ? Array.from(scope.querySelectorAll('input[type="radio"][name="' + escapeId(name) + '"]'))
          : [el];
        if (!group.some((radio) => radio.checked)) {
          missing.push(labelOf(group[0]));
        }
        continue;
      }
      if (el.type === 'checkbox') {
        if (!el.checked) {
          missing.push(labelOf(el));
        }
        continue;
      }
      if (!hasValue(el)) {
        missing.push(labelOf(el));
      }
    }
    return Array.from(new Set(missing));
  }

  function detectCaptcha() {
    const selectors = [
      'iframe[src*="recaptcha"]',
      'iframe[src*="hcaptcha"]',
      'iframe[src*="turnstile"]',
      'iframe[src*="challenges.cloudflare.com"]',
      '.g-recaptcha',
      '.h-captcha',
      '.cf-turnstile',
      '#challenge-form',
    ];
    if (selectors.some((selector) => document.querySelector(selector))) {
      return 'This form asks for a CAPTCHA.';
    }
    const text = norm(document.body ? document.body.innerText : '');
    if (/(verify you are human|confirm you are human|complete the captcha|solve the captcha|checking your browser)/.test(text)) {
      return 'This form asks for a CAPTCHA.';
    }
    return null;
  }

  function delay(ms) {
    return new Promise((resolve) => setTimeout(resolve, ms));
  }

  /**
   * An application form has identity fields, not just any recognisable one.
   *
   * A job board's search box is often labelled "Location"; filling it and
   * clicking submit would run a search, not an application. One email field
   * alone can be a newsletter signup. A resume input, or two identity fields,
   * is the signal that this is the right kind of page.
   */
  function hasApplicationField(root) {
    const keys = new Set(controls(root).map((el) => classify(el)));
    const identity = ['email', 'firstName', 'lastName', 'fullName', 'phone'].filter((key) => keys.has(key)).length;
    return keys.has('resume') || identity >= 2;
  }

  /**
   * The part of the page that is the application.
   *
   * A job page often has a header search box and a footer newsletter. Filling
   * every recognisable field on the page would put answers into both, and a
   * required field in the newsletter would block an otherwise complete
   * application. So the filler picks one form: a form with a resume upload, or
   * one with at least two identity fields and an application-shaped submit.
   * Only when no form exists does it fall back to <main>, and then to the page.
   */
  function chooseScope() {
    const scored = Array.from(document.querySelectorAll('form')).map((form) => {
      const keys = new Set(controls(form).map((el) => classify(el)));
      const identity = ['email', 'firstName', 'lastName', 'fullName', 'phone'].filter((key) => keys.has(key)).length;
      const file = keys.has('resume');
      const submit = findSubmit(form);
      const label = submit.button
        ? norm(submit.button.innerText || submit.button.value || submit.button.getAttribute('aria-label'))
        : '';
      const applicationSubmit = /(apply|submit|send application|submit application)/.test(label);
      return {
        form,
        identity,
        file,
        applicationSubmit,
        multiStep: submit.multiStep,
        score: (file ? 10 : 0) + identity * 2 + (applicationSubmit ? 3 : 0) + (submit.multiStep ? 1 : 0),
      };
    }).filter((entry) => entry.file || (entry.identity >= 2 && (entry.applicationSubmit || entry.multiStep)));
    scored.sort((a, b) => b.score - a.score);
    if (scored.length) {
      return scored[0].form;
    }

    const main = document.querySelector('main, [role="main"]');
    if (main && hasApplicationField(main)) {
      return main;
    }
    // A page with no <form> can still be an application — but only a file input
    // is strong enough evidence without the form boundary.
    if (document.querySelector('input[type="file"]') && hasApplicationField(document)) {
      return document;
    }
    return null;
  }

  function findApplyTrigger() {
    return Array.from(document.querySelectorAll('a, button, [role="button"]')).find((el) => {
      if (!visible(el)) {
        return false;
      }
      const text = norm(el.innerText || el.value || el.getAttribute('aria-label'));
      return /^(apply|apply now|apply for this (job|role|position)|start (your )?application|apply to this (job|role))$/.test(text);
    }) || null;
  }

  async function openFormIfNeeded() {
    // Client-rendered application forms often appear after the document is
    // "complete". Give the page six seconds to render one, and click an "Apply"
    // reveal once if it is still behind a button.
    let clicked = false;
    for (let attempt = 0; attempt < 24; attempt += 1) {
      if (chooseScope()) {
        return true;
      }
      if (!clicked) {
        const trigger = findApplyTrigger();
        if (trigger) {
          trigger.click();
          clicked = true;
        }
      }
      await delay(250);
    }
    return false;
  }

  function findSubmit(root) {
    // A submit control inside a form is the reliable signal. Header "Apply"
    // links and navigation buttons are not. If a form has several — a search
    // button beside the application button — prefer the one that says what it
    // does.
    const scope = root || document;
    const forms = Array.from(scope.querySelectorAll('form'));
    if (scope.tagName === 'FORM') {
      forms.unshift(scope);
    }
    for (const form of forms) {
      const candidates = Array.from(form.querySelectorAll('button[type="submit"], input[type="submit"]')).filter(visible);
      if (candidates.length) {
        const preferred = candidates.find((el) => /(submit|apply|send|finish|complete)/.test(
          norm(el.innerText || el.value || el.getAttribute('aria-label'))));
        return { button: preferred || candidates[0], multiStep: false };
      }
    }
    const buttons = Array.from(scope.querySelectorAll('button, input[type="submit"], [role="button"]')).filter(visible);
    for (const el of buttons) {
      const text = norm(el.innerText || el.value || el.getAttribute('aria-label'));
      if (/^(submit|submit application|submit your application|send application|send|apply|apply now|finish|complete application|complete)$/.test(text)) {
        return { button: el, multiStep: false };
      }
    }
    const multiStep = buttons.some((el) => {
      const text = norm(el.innerText || el.value || el.getAttribute('aria-label'));
      return /^(next|continue|save and continue|next step)$/.test(text);
    });
    return { button: null, multiStep };
  }

  function formatList(items) {
    if (items.length <= 1) {
      return items[0] || '';
    }
    return items.slice(0, 3).join(', ') + (items.length > 3 ? ' and more' : '');
  }

  /**
   * The one decision the filler makes for a matched packet answer.
   *
   * <p>It is a pure function so the legal and sensitive rules can be tested
   * without a browser. `block` is a stop for the person; `fill` is safe; `skip`
   * leaves the control alone. A legal checkbox is never a `fill`, and a required
   * one is always a `block`, even when the packet was confirmed.
   */
  function answerAction(question, answer) {
    if (!answer) {
      return { action: 'skip' };
    }
    const inputType = String((question && question.inputType) || '').toLowerCase();
    if (isLegalAnswer(answer)) {
      if (inputType === 'checkbox') {
        return question && question.required
          ? {
              action: 'block',
              reason: 'This form has a legal attestation you must check yourself: ' + question.text,
            }
          : { action: 'skip' };
      }
      if (!isConfirmed(answer) || !String(answer.answer || '').trim()) {
        return { action: 'skip' };
      }
      return { action: 'fill', value: String(answer.answer).trim() };
    }
    if (isSensitiveAnswer(answer) && !isConfirmed(answer)) {
      return {
        action: 'block',
        reason: 'This form asks a sensitive question that has not been confirmed: ' + question.text,
      };
    }
    const value = String(answer.answer || '').trim();
    return value ? { action: 'fill', value } : { action: 'skip' };
  }

  async function run(context) {
    const before = detectCaptcha();
    if (before) {
      return { status: 'blocked', reason: before };
    }
    if (!(await openFormIfNeeded())) {
      return { status: 'blocked', reason: 'No application form was found on this page.' };
    }
    const after = detectCaptcha();
    if (after) {
      return { status: 'blocked', reason: after };
    }

    const scope = chooseScope();
    if (!scope) {
      return { status: 'blocked', reason: 'No application form was found on this page.' };
    }

    let resumeAttached = false;
    let filled = 0;

    // 1. Fill the frozen packet's answers first. A free-text question that the
    //    profile loop would otherwise treat as a cover letter gets the tailored
    //    answer, not the generic letter. The question set includes checkboxes
    //    and radios so a legal attestation can be recognised and left alone.
    const questionControls = Array.from(scope.querySelectorAll('input, select, textarea')).filter((el) => {
      if (el.disabled || el.type === 'hidden' || el.type === 'file') {
        return false;
      }
      if (el.type === 'checkbox' || el.type === 'radio') {
        return true;
      }
      return visible(el);
    });
    const descriptors = questionControls.map((el) => ({
      element: el,
      label: groupLabel(el) || directLabel(el),
      name: el.getAttribute('name'),
      id: el.getAttribute('id'),
      placeholder: el.getAttribute('placeholder'),
      ariaLabel: el.getAttribute('aria-label'),
      autocomplete: el.getAttribute('autocomplete'),
      inputType: el.tagName === 'SELECT' ? 'select' : (el.type || el.tagName.toLowerCase()),
      required: isRequired(el),
      options: el.tagName === 'SELECT' ? Array.from(el.options).map((option) => option.textContent || '') : [],
    }));
    const questions = extractQuestions(descriptors);
    const packetAnswers = (context.packet && context.packet.answers) || [];
    for (const question of questions) {
      if (!question.element) {
        continue;
      }
      const answer = matchAnswer(question.text, packetAnswers);
      if (!answer) {
        continue;
      }
      const decision = answerAction(question, answer);
      if (decision.action === 'block') {
        return { status: 'blocked', reason: decision.reason };
      }
      if (decision.action !== 'fill' || hasValue(question.element)) {
        continue;
      }
      const value = decision.value;
      const ok = question.element.tagName === 'SELECT'
        ? fillSelect(question.element, value)
        : (question.element.type === 'radio' || question.element.type === 'checkbox')
          ? fillChoice(question.element, value)
          : fillText(question.element, value);
      if (ok) {
        filled += 1;
      }
    }

    // 2. Fill the rest from the saved profile. The answer loop above already
    //    filled matching free-text and sensitive controls, so this loop skips
    //    anything that now has a value.
    for (const el of controls(scope)) {
      const key = classify(el);
      if (!key || key === 'sensitive') {
        continue;
      }
      if (key === 'resume') {
        if (context.resumeBase64 && !hasValue(el)) {
          attachFile(el, context.resumeBase64, context.resumeName);
          resumeAttached = true;
          filled += 1;
        }
        continue;
      }
      const value = valueFor(key, context);
      if (!value || hasValue(el)) {
        continue;
      }
      const ok = el.tagName === 'SELECT' ? fillSelect(el, value) : fillText(el, value);
      if (ok) {
        filled += 1;
      }
    }

    const fileInputs = Array.from(scope.querySelectorAll('input[type="file"]')).filter((el) => !el.disabled);
    const resumePresent = fileInputs.length === 0 || fileInputs.some((el) => el.files && el.files.length > 0) || resumeAttached;
    if (!resumePresent) {
      return { status: 'blocked', reason: 'The résumé file could not be attached to this form.' };
    }

    const missing = requiredMissing(scope);
    if (missing.length) {
      const list = formatList(missing);
      return {
        status: 'blocked',
        reason: 'This form asks for ' + list + (/[?.!]$/.test(list) ? '' : '.'),
        missing,
      };
    }

    const submit = findSubmit(scope);
    if (!submit.button) {
      return {
        status: 'blocked',
        reason: submit.multiStep ? 'This form has more than one step.' : 'No submit button was found on this page.',
      };
    }

    const beforeSubmit = {
      url: location.href.toLowerCase(),
      text: (document.body ? document.body.innerText : '').toLowerCase(),
    };
    submit.button.click();
    return { status: 'clicked', filled, beforeSubmit };
  }

  globalThis.PelagicFiller = {
    run,
    classifySignals,
    questionKind,
    extractQuestions,
    matchAnswer,
    answerAction,
    isSensitiveAnswer,
    isLegalAnswer,
    isConfirmed,
    chooseOption,
    preference,
    valueFor,
    norm,
  };
})();
