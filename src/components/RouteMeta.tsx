import { useEffect } from 'react'
import { useLocation } from 'react-router-dom'

interface PageMeta {
  title: string
  description: string
  noindex?: boolean
}

const DEFAULT_META: PageMeta = {
  title: 'Pelagic — Know the fit before you apply',
  description:
    'Pelagic scores a resume against a specific job posting with axis scores, keyword evidence, and ATS parse checks — not a black-box match percentage.',
}

const PAGE_META: Record<string, PageMeta> = {
  '/': DEFAULT_META,
  '/method': {
    title: 'How scoring works — Pelagic',
    description:
      'The five axes, their published weights, the worked example, and the limits of a resume-to-role score.',
  },
  '/anatomy': {
    title: 'Score anatomy — Pelagic',
    description:
      'Open a real sample report piece by piece: axis scores, matched terms, the evidence behind them, and the gaps.',
  },
  '/field-guide': {
    title: 'Field guide — Pelagic',
    description:
      'A short pre-flight guide to reading a fit score before you apply: six checks, three questions, and the limits.',
  },
  '/about': {
    title: 'About us — Pelagic',
    description:
      'Why Pelagic exists, who it is for, the rules it keeps, the name, and the guardrails that keep the score honest.',
  },
  '/pricing': {
    title: 'Pricing — Pelagic',
    description:
      'Free evaluation workspace, Starter for an active search, and Pro for full volume. Billing stays visibly disconnected until Stripe is configured.',
  },
  '/jobs': {
    title: 'Job search — Pelagic',
    description:
      'Search live public postings, score them against your resume, and track the roles worth pursuing.',
    noindex: true,
  },
  '/jobs/import': {
    title: 'Import roles — Pelagic',
    description:
      'Import a CSV or JSON job list, or capture a posting you are viewing, with source and easy-apply labels.',
    noindex: true,
  },
  '/role-library': {
    title: 'Role library — Pelagic',
    description:
      'A public library of real postings scored against the same sample resume, with the evidence and gaps shown.',
  },
  '/privacy': {
    title: 'Privacy — Pelagic',
    description: 'How Pelagic handles account, resume, evaluation, and sourcing data.',
  },
  '/terms': {
    title: 'Terms — Pelagic',
    description: 'The terms that govern use of Pelagic.',
  },
  '/dpa': {
    title: 'Data Processing Addendum — Pelagic',
    description: 'The draft data processing terms for business customers that use Pelagic.',
  },
  '/login': {
    title: 'Sign in — Pelagic',
    description: 'Sign in to the Pelagic workspace.',
    noindex: true,
  },
  '/verify': {
    title: 'Verify your email — Pelagic',
    description: 'Confirm the email address on a Pelagic account.',
    noindex: true,
  },
  '/reset': {
    title: 'Reset your password — Pelagic',
    description: 'Choose a new password for a Pelagic account.',
    noindex: true,
  },
  '/auth/callback': {
    title: 'Signing in — Pelagic',
    description: 'Completing sign-in to Pelagic.',
    noindex: true,
  },
  '/evaluate': {
    title: 'Evaluate a role — Pelagic',
    description: 'Score a resume against a specific posting in the Pelagic workspace.',
    noindex: true,
  },
  '/report': {
    title: 'Report — Pelagic',
    description: 'A saved Pelagic evaluation report.',
    noindex: true,
  },
  '/tracker': {
    title: 'Tracker — Pelagic',
    description: 'Your saved roles, the report behind each one, and where it stands.',
    noindex: true,
  },
  '/dashboard': {
    title: 'Control room — Pelagic',
    description: 'The automation queue, review gate, and plan allowance.',
    noindex: true,
  },
  '/dashboard/automation': {
    title: 'Automation queue — Pelagic',
    description: 'Prepared packets, the review gate, and the browser queue.',
    noindex: true,
  },
  '/dashboard/subscription': {
    title: 'Plan and quota — Pelagic',
    description: 'Your Pelagic allowance, standing instruction, and billing status.',
    noindex: true,
  },
  '/billing': {
    title: 'Plan and quota — Pelagic',
    description: 'Your Pelagic allowance, standing instruction, and billing status.',
    noindex: true,
  },
  '/account': {
    title: 'Account — Pelagic',
    description: 'Your Pelagic profile, resume versions, and application answers.',
    noindex: true,
  },
  '/digest/unsubscribe': {
    title: 'Unsubscribe from a saved search — Pelagic',
    description: 'Turn off the new-role email for one saved search. The search itself stays.',
    noindex: true,
  },
}

function setMeta(selector: string, attributes: Record<string, string>) {
  let element = document.head.querySelector<HTMLMetaElement>(selector)
  if (!element) {
    element = document.createElement('meta')
    document.head.appendChild(element)
  }
  for (const [name, value] of Object.entries(attributes)) {
    element.setAttribute(name, value)
  }
}

function setCanonical(href: string) {
  let element = document.head.querySelector<HTMLLinkElement>('link[rel="canonical"]')
  if (!element) {
    element = document.createElement('link')
    element.rel = 'canonical'
    document.head.appendChild(element)
  }
  element.href = href
}

export default function RouteMeta() {
  const { pathname } = useLocation()

  useEffect(() => {
    const meta = PAGE_META[pathname] ?? {
      title: 'Page not found — Pelagic',
      description: 'The page you asked for is not here.',
      noindex: true,
    }
    const origin = window.location.origin
    const url = `${origin}${pathname}`

    document.title = meta.title
    setMeta('meta[name="description"]', { name: 'description', content: meta.description })
    setMeta('meta[name="robots"]', {
      name: 'robots',
      content: meta.noindex ? 'noindex, nofollow' : 'index, follow',
    })
    setMeta('meta[property="og:title"]', { property: 'og:title', content: meta.title })
    setMeta('meta[property="og:description"]', {
      property: 'og:description',
      content: meta.description,
    })
    setMeta('meta[property="og:url"]', { property: 'og:url', content: url })
    setMeta('meta[property="og:type"]', { property: 'og:type', content: 'website' })
    setMeta('meta[property="og:site_name"]', { property: 'og:site_name', content: 'Pelagic' })
    setMeta('meta[property="og:image"]', {
      property: 'og:image',
      content: `${origin}/images/cfe1591b1db68bfda905998882f79894.jpg`,
    })
    setMeta('meta[name="twitter:card"]', {
      name: 'twitter:card',
      content: 'summary_large_image',
    })
    setMeta('meta[name="twitter:title"]', { name: 'twitter:title', content: meta.title })
    setMeta('meta[name="twitter:description"]', {
      name: 'twitter:description',
      content: meta.description,
    })
    setCanonical(url)
  }, [pathname])

  return null
}
