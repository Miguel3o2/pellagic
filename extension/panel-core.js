/**
 * Pure rules for the in-page Pelagic job panel.
 *
 * <p>This file is loaded as a content script, but it deliberately does not read
 * the DOM when it loads. It decides which hosts get the automatic launcher,
 * which URLs look like a single posting, and how to clean a captured draft.
 * Keeping those rules here means the browser and the Node test runner share one
 * definition instead of drifting apart.
 */
(() => {
  'use strict';

  const BOARD_HOSTS = [
    'linkedin.com',
    'wellfound.com',
    'angel.co',
    'dice.com',
    'ziprecruiter.com',
    'monster.com',
    'careerbuilder.com',
    'seek.com.au',
    'naukri.com',
    'bayt.com',
    'reed.co.uk',
    'totaljobs.com',
    'cv-library.co.uk',
    'stepstone.de',
    'xing.com',
    'workatastartup.com',
    'himalayas.app',
    'remoteok.com',
    'remotive.com',
    'arbeitnow.com',
    'hiring.cafe',
    'otta.com',
    'builtin.com',
  ];

  const ATS_HOSTS = [
    'greenhouse.io',
    'lever.co',
    'ashbyhq.com',
    'workable.com',
    'smartrecruiters.com',
    'jobvite.com',
    'icims.com',
    'taleo.net',
    'successfactors.com',
    'successfactors.eu',
    'breezy.hr',
    'recruitee.com',
    'teamtailor.com',
    'personio.de',
    'bamboohr.com',
    'applytojob.com',
    'jazzhr.com',
    'workday.com',
    'myworkdayjobs.com',
    'ultipro.com',
    'paylocity.com',
    'dayforcehcm.com',
    'jobscore.com',
    'recruiterbox.com',
    'jobadder.com',
    'pinpointhq.com',
    'comeet.com',
    'gem.com',
  ];

  // A card is the thing a person clicks in a list. The selectors are
  // intentionally generous because job boards rename their markup often; the
  // final check still has to produce a title or company before the panel opens.
  const JOB_CARD_SELECTOR = [
    '[data-job-id]',
    '[data-occludable-job-id]',
    '[data-jk]',
    '[data-jobid]',
    '.job-card-container',
    '.jobs-search-results__list-item',
    '.job_seen_beacon',
    '.jobsearch-ResultsList > li',
    'li[data-test="jobListing"]',
    'article[data-test="jobListing"]',
    'article[data-automation="normalJob"]',
    '[data-automation="jobCard"]',
    '[itemtype*="JobPosting"]',
    'a[href*="/jobs/view/"]',
    'a[href*="viewjob"]',
    'a[href*="job-listing"]',
    'a[href*="job-openings"]',
    'a[href*="/job/"]',
  ].join(',');

  const UNUSABLE_TITLES = /^(linkedin|indeed|glassdoor|jobstreet|jobs?|job search|job details|job description|search results|careers?|home|apply)$/i;

  function hostOf(hostname) {
    return String(hostname || '').toLowerCase().replace(/\.$/, '');
  }

  function endsWithDomain(host, domain) {
    return host === domain || host.endsWith('.' + domain);
  }

  function isLinkedInHost(host) {
    return endsWithDomain(host, 'linkedin.com');
  }

  function isIndeedHost(host) {
    return host === 'indeed.com'
      || host.endsWith('.indeed.com')
      || /(^|\.)indeed\.(?:co\.[a-z]{2}|com\.[a-z]{2}|[a-z]{2})$/.test(host);
  }

  function isGlassdoorHost(host) {
    return host === 'glassdoor.com'
      || host.endsWith('.glassdoor.com')
      || /(^|\.)glassdoor\.(?:co\.[a-z]{2}|com\.[a-z]{2}|[a-z]{2})$/.test(host);
  }

  function isJobStreetHost(host) {
    return host === 'jobstreet.com'
      || host.endsWith('.jobstreet.com')
      || /(^|\.)jobstreet\.(?:com|co\.[a-z]{2}|com\.[a-z]{2})$/.test(host);
  }

  function isBoardHost(host) {
    return isLinkedInHost(host)
      || isIndeedHost(host)
      || isGlassdoorHost(host)
      || isJobStreetHost(host)
      || BOARD_HOSTS.some((domain) => endsWithDomain(host, domain));
  }

  function isAtsHost(host) {
    return ATS_HOSTS.some((domain) => endsWithDomain(host, domain));
  }

  function isSupportedHost(hostname) {
    const host = hostOf(hostname);
    return Boolean(host) && (isBoardHost(host) || isAtsHost(host));
  }

  function siteForHost(hostname) {
    const host = hostOf(hostname);
    if (isLinkedInHost(host)) return 'linkedin';
    if (isIndeedHost(host)) return 'indeed';
    if (isGlassdoorHost(host)) return 'glassdoor';
    if (isJobStreetHost(host)) return 'jobstreet';
    if (isAtsHost(host)) return 'ats';
    if (isBoardHost(host)) return 'board';
    return 'generic';
  }

  function parseUrl(href) {
    try {
      const url = new URL(String(href || ''));
      if (url.protocol !== 'http:' && url.protocol !== 'https:') return null;
      return url;
    } catch {
      return null;
    }
  }

  function hasQuery(url, names) {
    const query = url.search.toLowerCase();
    return names.some((name) => new RegExp('(^|[?&])' + name + '=').test(query));
  }

  function isLinkedInJobUrl(url) {
    return /^\/jobs\/view\//i.test(url.pathname)
      || hasQuery(url, ['currentjobid']);
  }

  function isIndeedJobUrl(url) {
    return /\/viewjob/i.test(url.pathname)
      || /\/job\//i.test(url.pathname)
      || hasQuery(url, ['jk', 'vjk']);
  }

  function isGlassdoorJobUrl(url) {
    return /\/job-listing\//i.test(url.pathname)
      || hasQuery(url, ['joblistingid', 'jl']);
  }

  function isJobStreetJobUrl(url) {
    return /\/job\//i.test(url.pathname)
      || hasQuery(url, ['jobid']);
  }

  function isAtsJobUrl(url) {
    const host = hostOf(url.hostname);
    const path = url.pathname.toLowerCase();
    if (endsWithDomain(host, 'myworkdayjobs.com') || endsWithDomain(host, 'workday.com')) {
      return /\/job\//i.test(path) || /\/details\//i.test(path);
    }
    if (hasQuery(url, ['job', 'jobid', 'job_id', 'gh_jid', 'career_ns', 'jobpostingid'])) {
      return true;
    }
    if (/\/(search|jobs|careers|positions|openings|vacancies)\/?$/i.test(path)) {
      return false;
    }
    return path.split('/').filter(Boolean).length >= 2;
  }

  function isGenericJobUrl(url) {
    const path = url.pathname.toLowerCase();
    if (!path || path === '/') return false;
    if (/\/(search|jobs|careers|career|positions|openings|vacancies|job-search|jobsearch)\/?$/.test(path)) {
      return false;
    }
    if (/\/(jobs?|careers?)\/(search|results|list|all|category|categories|locations?|companies?)\/?/i.test(path)) {
      return false;
    }
    if (/\/(job|jobs|careers?|roles?|position|positions|opening|openings|vacancy|vacancies|apply|j|p|o|jobdetail|job-openings|job-details|stellenangebote|offres-emploi|empleos|vagas)\/[^/]+/i.test(path)) {
      return true;
    }
    return hasQuery(url, ['jk', 'vjk', 'jobid', 'job_id', 'gh_jid', 'lever-origin', 'ashby_jid', 'jobpostingid']);
  }

  function isJobDetailUrl(href) {
    const url = parseUrl(href);
    if (!url) return false;
    const host = hostOf(url.hostname);
    if (isLinkedInHost(host)) return isLinkedInJobUrl(url);
    if (isIndeedHost(host)) return isIndeedJobUrl(url);
    if (isGlassdoorHost(host)) return isGlassdoorJobUrl(url);
    if (isJobStreetHost(host)) return isJobStreetJobUrl(url);
    if (isAtsHost(host)) return isAtsJobUrl(url);
    return isGenericJobUrl(url);
  }

  function isJobLink(href) {
    return isJobDetailUrl(href);
  }

  /**
   * A click counts when it lands in a known card, follows a posting link, or
   * happens on a page that is already a single posting. The panel still waits
   * for a title or company before it appears, so a stray click cannot create a
   * blank card.
   */
  function isJobClick(target, href) {
    if (!target || typeof target.closest !== 'function') return false;
    try {
      if (target.closest(JOB_CARD_SELECTOR)) return true;
      const link = target.closest('a[href]');
      if (link && isJobLink(link.href)) return true;
    } catch {
      return false;
    }
    return isJobDetailUrl(href);
  }

  function text(value, max) {
    const clean = String(value == null ? '' : value).replace(/\s+/g, ' ').trim();
    return clean ? clean.slice(0, max) : '';
  }

  function isoDate(value) {
    const textValue = String(value || '').trim();
    return /^\d{4}-\d{2}-\d{2}$/.test(textValue) ? textValue : undefined;
  }

  function cleanJob(job) {
    if (!job || typeof job !== 'object') return null;
    const jobTitle = text(job.jobTitle, 255);
    const company = text(job.company, 255);
    if (!jobTitle && !company) return null;
    return {
      jobTitle: jobTitle || undefined,
      company: company || undefined,
      location: text(job.location, 255) || undefined,
      jobUrl: text(job.jobUrl, 1024) || undefined,
      jobDescription: text(job.jobDescription, 100000) || undefined,
      source: (text(job.source, 32) || 'CAPTURED').toUpperCase(),
      easyApply: Boolean(job.easyApply),
      postedAt: isoDate(job.postedAt),
    };
  }

  function isPlausibleJob(job) {
    const clean = cleanJob(job);
    if (!clean) return false;
    if (clean.jobTitle && UNUSABLE_TITLES.test(clean.jobTitle)) return false;
    if (clean.company && UNUSABLE_TITLES.test(clean.company)) return false;
    return Boolean(clean.jobTitle || clean.company);
  }

  function jobKey(job) {
    const clean = cleanJob(job);
    if (!clean) return '';
    return clean.jobUrl || [clean.jobTitle || '', clean.company || ''].join('|');
  }

  function sourceLabel(source, hostname) {
    switch (String(source || '').toUpperCase()) {
      case 'LINKEDIN':
        return 'LinkedIn';
      case 'INDEED':
        return 'Indeed';
      case 'GLASSDOOR':
        return 'Glassdoor';
      case 'JOBSTREET':
        return 'JobStreet';
      case 'SOURCED':
        return 'Pelagic feed';
      case 'IMPORTED':
        return 'Imported';
      case 'PASTED':
        return 'Pasted';
      case 'OTHER':
        return 'Other';
      default: {
        const host = hostOf(hostname || '');
        if (isAtsHost(host)) return 'Company site';
        if (isBoardHost(host)) return 'Job board';
        return 'Captured';
      }
    }
  }

  globalThis.PelagicPanelCore = {
    JOB_CARD_SELECTOR,
    isSupportedHost,
    siteForHost,
    isJobDetailUrl,
    isJobLink,
    isJobClick,
    cleanJob,
    isPlausibleJob,
    jobKey,
    sourceLabel,
  };
})();
