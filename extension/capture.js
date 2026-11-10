/**
 * Read the job posting the customer is already looking at.
 *
 * <p>This file is injected into the active tab only after the customer presses
 * Capture. It prefers the page's own schema.org JobPosting data, then falls back
 * to the visible heading and meta description. It does not walk the site, open
 * links, or send anything until the service worker has a complete draft.
 */
(() => {
  'use strict';

  const EASY_APPLY = /\b(easy apply|easily apply|indeed apply|quick apply)\b/i;

  function sourceForHost(hostname) {
    const host = String(hostname || '').toLowerCase();
    if (host === 'linkedin.com' || host.endsWith('.linkedin.com')) return 'LINKEDIN';
    if (host === 'indeed.com' || host.endsWith('.indeed.com')
      || host === 'indeed.co.uk' || host.endsWith('.indeed.co.uk')
      || host === 'indeed.ca' || host.endsWith('.indeed.ca')) return 'INDEED';
    if (host === 'glassdoor.com' || host.endsWith('.glassdoor.com')
      || host === 'glassdoor.co.uk' || host.endsWith('.glassdoor.co.uk')
      || host === 'glassdoor.ca' || host.endsWith('.glassdoor.ca')) return 'GLASSDOOR';
    if (host === 'jobstreet.com' || host.endsWith('.jobstreet.com')
      || host === 'jobstreet.com.my' || host.endsWith('.jobstreet.com.my')
      || host === 'jobstreet.co.id' || host.endsWith('.jobstreet.co.id')
      || host === 'jobstreet.com.sg' || host.endsWith('.jobstreet.com.sg')
      || host === 'jobstreet.com.ph' || host.endsWith('.jobstreet.com.ph')) return 'JOBSTREET';
    return 'CAPTURED';
  }

  function stripHtml(value) {
    return String(value || '')
      .replace(/<script[\s\S]*?<\/script>/gi, ' ')
      .replace(/<style[\s\S]*?<\/style>/gi, ' ')
      .replace(/<[^>]+>/g, ' ')
      .replace(/&nbsp;/gi, ' ')
      .replace(/&amp;/gi, '&')
      .replace(/&lt;/gi, '<')
      .replace(/&gt;/gi, '>')
      .replace(/&quot;/gi, '"')
      .replace(/&#39;/gi, "'")
      .replace(/\s+/g, ' ')
      .trim();
  }

  function parseEasyApply(value) {
    return EASY_APPLY.test(String(value || ''));
  }

  function detectEasyApply(doc) {
    const candidates = Array.from(doc.querySelectorAll(
      'button, a, [role="button"], [class*="easy" i], [data-testid*="easy" i], [aria-label*="easy" i]'
    ));
    return candidates.some((element) => {
      if (!element || element.getClientRects().length === 0) return false;
      return parseEasyApply(element.innerText || element.textContent || '');
    });
  }

  function firstText(doc, selectors) {
    for (const selector of selectors) {
      const element = doc.querySelector(selector);
      const value = element && (element.innerText || element.textContent || element.getAttribute('content'));
      if (value && String(value).trim()) return String(value).trim();
    }
    return '';
  }

  function meta(doc, selector) {
    const element = doc.querySelector(selector);
    return element ? String(element.getAttribute('content') || '').trim() : '';
  }

  function firstAttribute(doc, selector, attribute) {
    const element = doc.querySelector(selector);
    return element ? String(element.getAttribute(attribute) || '').trim() : '';
  }

  function locationFrom(value) {
    if (!value) return '';
    if (Array.isArray(value)) {
      return value.map(locationFrom).filter(Boolean).join('; ');
    }
    if (typeof value === 'string') return value.trim();
    if (value.address) {
      if (typeof value.address === 'string') return value.address.trim();
      return [
        value.address.addressLocality,
        value.address.addressRegion,
        value.address.addressCountry,
      ].filter(Boolean).join(', ');
    }
    return '';
  }

  function isoDate(value) {
    const text = String(value || '').trim();
    if (!text) return undefined;
    const match = text.match(/^\d{4}-\d{2}-\d{2}/);
    if (match) return match[0];
    const parsed = new Date(text);
    if (Number.isNaN(parsed.getTime())) return undefined;
    return parsed.toISOString().slice(0, 10);
  }

  function jsonLdJob(doc) {
    const nodes = Array.from(doc.querySelectorAll('script[type="application/ld+json"]'));
    const queue = [];
    for (const node of nodes) {
      try {
        queue.push(JSON.parse(node.textContent || ''));
      } catch {
        // A malformed block on the page is not a reason to stop reading the
        // others; many sites ship several independent JSON-LD blocks.
      }
    }

    while (queue.length) {
      const value = queue.shift();
      if (!value || typeof value !== 'object') continue;
      if (Array.isArray(value)) {
        queue.push(...value);
        continue;
      }
      if (Array.isArray(value['@graph'])) {
        queue.push(...value['@graph']);
      }
      const type = value['@type'];
      const types = Array.isArray(type) ? type : [type];
      if (types.includes('JobPosting')) return value;
    }
    return null;
  }

  function fromJsonLd(job, page) {
    const context = page || {};
    const title = stripHtml(job.title || job.name || '');
    const companyValue = job.hiringOrganization;
    const company = typeof companyValue === 'string'
      ? companyValue
      : stripHtml((companyValue && companyValue.name) || '');
    return {
      jobTitle: title || undefined,
      company: company || undefined,
      location: locationFrom(job.jobLocation) || undefined,
      jobUrl: String(job.url || context.url || '').trim() || undefined,
      jobDescription: stripHtml(job.description || '') || undefined,
      postedAt: isoDate(job.datePosted),
      easyApply: Boolean(context.easyApply),
      source: sourceForHost(context.hostname || ''),
    };
  }

  function extract() {
    const canonical = document.querySelector('link[rel="canonical"]');
    const url = (canonical && canonical.href) || location.href;
    const page = {
      url,
      hostname: location.hostname,
      easyApply: detectEasyApply(document),
    };
    const posting = jsonLdJob(document);
    if (posting) {
      const job = fromJsonLd(posting, page);
      if (job.jobTitle || job.company) return job;
    }

    const title = firstText(document, ['h1', '[itemprop="title"]'])
      || meta(document, 'meta[property="og:title"]')
      || document.title;
    const description = meta(document, 'meta[property="og:description"]')
      || meta(document, 'meta[name="description"]');
    const postedAt = isoDate(firstAttribute(document, 'time[datetime]', 'datetime'))
      || isoDate(firstText(document, ['[itemprop="datePosted"]']));

    return {
      jobTitle: stripHtml(title) || undefined,
      company: stripHtml(firstText(document, ['[itemprop="hiringOrganization"]', '[itemprop="hiringOrganization"] [itemprop="name"]']))
        || undefined,
      location: stripHtml(firstText(document, ['[itemprop="jobLocation"]', '[itemprop="jobLocation"] [itemprop="address"]']))
        || undefined,
      jobUrl: url,
      jobDescription: stripHtml(description) || undefined,
      postedAt,
      easyApply: page.easyApply,
      source: sourceForHost(page.hostname),
    };
  }

  globalThis.PelagicCapture = {
    sourceForHost,
    stripHtml,
    parseEasyApply,
    detectEasyApply,
    locationFrom,
    isoDate,
    jsonLdJob,
    fromJsonLd,
    extract,
  };
})();
