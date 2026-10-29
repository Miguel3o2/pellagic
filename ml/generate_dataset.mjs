#!/usr/bin/env node
// Generates synthetic resume/posting pairs and labels them with the real
// TypeScript scorer. No customer resume, account, or tracker row is read.
//
// The scorer is loaded through Vite SSR for the same reason
// tools/generate-scoring-golden.mjs does it: there must be one scoring
// implementation, not a Python copy that can drift from it.
//
//     node ml/generate_dataset.mjs --groups 200 --variants 10 --seed 42
//
// Output is JSONL under ml/data/ (ignored by git). The test split is by job
// group, so a resume variant of a test job is never seen during training.

import { mkdirSync, writeFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { createServer } from 'vite'

const here = dirname(fileURLToPath(import.meta.url))
const root = join(here, '..')

function readArg(name, fallback) {
  const index = process.argv.indexOf(`--${name}`)
  if (index === -1) return fallback
  const value = process.argv[index + 1]
  if (value === undefined || value.startsWith('--')) return true
  return value
}

const groups = Number(readArg('groups', 200))
const variants = Number(readArg('variants', 10))
const seed = Number(readArg('seed', 42))
const outPath = String(readArg('out', join(here, 'data', 'synthetic.jsonl')))

if (!Number.isInteger(groups) || groups < 1) {
  throw new Error('--groups must be a positive integer')
}
if (!Number.isInteger(variants) || variants < 1) {
  throw new Error('--variants must be a positive integer')
}
if (!Number.isInteger(seed)) {
  throw new Error('--seed must be an integer')
}

// ---------------------------------------------------------------------------
// Deterministic random helpers
// ---------------------------------------------------------------------------

function mulberry32(seedValue) {
  let state = seedValue >>> 0
  return function random() {
    state = (state + 0x6d2b79f5) | 0
    let t = Math.imul(state ^ (state >>> 15), 1 | state)
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296
  }
}

function pick(rng, values) {
  return values[Math.floor(rng() * values.length)]
}

function randInt(rng, min, max) {
  return min + Math.floor(rng() * (max - min + 1))
}

function shuffle(rng, values) {
  const copy = [...values]
  for (let i = copy.length - 1; i > 0; i -= 1) {
    const j = Math.floor(rng() * (i + 1))
    ;[copy[i], copy[j]] = [copy[j], copy[i]]
  }
  return copy
}

function clamp(value, min, max) {
  return Math.min(max, Math.max(min, value))
}

// ---------------------------------------------------------------------------
// Skill vocabulary
//
// Keys are the canonical terms in src/lib/evaluate.ts. Evidence phrases use
// the aliases the scorer already knows, so the model sees the same surface
// variation the product does. No phrase claims a skill the synthetic resume
// does not have.
// ---------------------------------------------------------------------------

const SKILLS = {
  python: {
    label: 'Python',
    evidence: [
      'Built Python services for batch and streaming data',
      'Automated model training and reporting with Python',
    ],
  },
  pytorch: {
    label: 'PyTorch',
    evidence: [
      'Trained PyTorch models for ranking and retrieval',
      'Shipped torch-based inference services',
    ],
  },
  tensorflow: {
    label: 'TensorFlow',
    evidence: [
      'Built TensorFlow training jobs for production models',
      'Used Keras to prototype and ship neural models',
    ],
  },
  'scikit-learn': {
    label: 'scikit-learn',
    evidence: [
      'Built scikit-learn pipelines for tabular models',
      'Used sklearn for feature selection and evaluation',
    ],
  },
  lightgbm: {
    label: 'LightGBM',
    evidence: [
      'Trained LightGBM models on large event tables',
      'Used GBDT models for ranking and risk scoring',
    ],
  },
  xgboost: {
    label: 'XGBoost',
    evidence: [
      'Trained XGBoost models for risk and fraud problems',
      'Used XGB for tabular baselines and feature selection',
    ],
  },
  spark: {
    label: 'Spark',
    evidence: [
      'Processed event data with Spark',
      'Wrote PySpark jobs for feature generation',
    ],
  },
  sql: {
    label: 'SQL',
    evidence: [
      'Wrote SQL against Postgres for analysis and features',
      'Modeled warehouse tables and wrote SQL for reporting',
    ],
  },
  aws: {
    label: 'AWS',
    evidence: [
      'Deployed services on AWS with S3 and SageMaker',
      'Ran training and inference jobs on AWS',
    ],
  },
  gcp: {
    label: 'GCP',
    evidence: [
      'Deployed services on Google Cloud and Vertex',
      'Used BigQuery and Vertex for model workflows',
    ],
  },
  docker: {
    label: 'Docker',
    evidence: [
      'Containerized services with Docker',
      'Built reproducible containers for training and serving',
    ],
  },
  kubernetes: {
    label: 'Kubernetes',
    evidence: [
      'Ran services on Kubernetes with autoscaling',
      'Operated k8s workloads and rollout policies',
    ],
  },
  fastapi: {
    label: 'FastAPI',
    evidence: [
      'Served models with FastAPI and typed request schemas',
      'Built Flask endpoints for internal model tools',
    ],
  },
  mlflow: {
    label: 'MLflow',
    evidence: [
      'Tracked experiments in MLflow',
      'Used W&B for experiment tracking and comparison',
    ],
  },
  terraform: {
    label: 'Terraform',
    evidence: [
      'Provisioned infrastructure with Terraform',
      'Wrote IaC for repeatable training environments',
    ],
  },
  ranking: {
    label: 'Ranking',
    evidence: [
      'Improved ranking with learning-to-rank models',
      'Tuned NDCG and built a rerank stage for search',
    ],
  },
  retrieval: {
    label: 'Retrieval',
    evidence: [
      'Built a two-tower retrieval system for recommendations',
      'Shipped a recommender and its candidate generation pipeline',
    ],
  },
  nlp: {
    label: 'NLP',
    evidence: [
      'Built NLP pipelines with named-entity recognition',
      'Used spaCy and transformers for text classification',
    ],
  },
  llm: {
    label: 'LLM',
    evidence: [
      'Fine-tuned LLMs for domain-specific classification',
      'Shipped a language model evaluation and serving stack',
    ],
  },
  rag: {
    label: 'RAG',
    evidence: [
      'Built retrieval-augmented generation for internal search',
      'Shipped a RAG service with citation and fallback handling',
    ],
  },
  'a/b testing': {
    label: 'A/B Testing',
    evidence: [
      'Ran A/B testing and read out results to product teams',
      'Designed an online experiment with guardrail metrics',
    ],
  },
  'feature stores': {
    label: 'Feature Stores',
    evidence: [
      'Built a feature store used by several model teams',
      'Owned a feature pipeline with point-in-time joins',
    ],
  },
  mlops: {
    label: 'MLOps',
    evidence: [
      'Set up a model registry and promotion workflow',
      'Added model monitoring, alerts, and rollback paths',
    ],
  },
  'computer vision': {
    label: 'Computer Vision',
    evidence: [
      'Trained object detection models for warehouse images',
      'Built computer vision pipelines for quality checks',
    ],
  },
  calibration: {
    label: 'Calibration',
    evidence: [
      'Calibrated risk scores and monitored drift',
      'Used calibrated probabilities for decision thresholds',
    ],
  },
  embeddings: {
    label: 'Embeddings',
    evidence: [
      'Trained embeddings with an encoder and vector index',
      'Built vector search over a large document corpus',
    ],
  },
  hipaa: {
    label: 'HIPAA',
    evidence: [
      'Handled HIPAA data with audit and access controls',
      'Worked with clinical EHR data under privacy review',
    ],
  },
  'credit risk': {
    label: 'Credit Risk',
    evidence: [
      'Built credit risk scorecards for underwriting',
      'Modeled PD/LGD and documented model risk controls',
    ],
  },
  search: {
    label: 'Search',
    evidence: [
      'Improved search relevance and query understanding',
      'Owned search quality metrics and relevance reviews',
    ],
  },
  typescript: {
    label: 'TypeScript',
    evidence: [
      'Built React and Node services for internal tools',
      'Shipped TypeScript clients for model APIs',
    ],
  },
  go: {
    label: 'Go',
    evidence: [
      'Wrote Go services for low-latency inference',
      'Built Golang workers for batch scoring',
    ],
  },
}

// ---------------------------------------------------------------------------
// Job templates
// ---------------------------------------------------------------------------

const TEMPLATES = [
  {
    id: 'search-ml',
    title: 'Machine Learning Engineer',
    resumeTitle: 'Machine Learning Engineer',
    seniority: 'Senior',
    years: 5,
    domain: 'Search / Relevance',
    domainPhrase: 'search relevance',
    skills: ['python', 'pytorch', 'ranking', 'retrieval', 'embeddings', 'a/b testing', 'aws', 'kubernetes'],
  },
  {
    id: 'recsys-ml',
    title: 'Machine Learning Engineer',
    resumeTitle: 'Machine Learning Engineer',
    seniority: 'Senior',
    years: 5,
    domain: 'Search / Recommendations',
    domainPhrase: 'recommendation systems',
    skills: ['python', 'pytorch', 'retrieval', 'ranking', 'feature stores', 'mlops', 'spark', 'gcp'],
  },
  {
    id: 'nlp-llm',
    title: 'Machine Learning Engineer',
    resumeTitle: 'Machine Learning Engineer',
    seniority: 'Mid',
    years: 3,
    domain: 'NLP / LLM',
    domainPhrase: 'natural language processing',
    skills: ['python', 'nlp', 'llm', 'rag', 'embeddings', 'pytorch', 'fastapi', 'aws'],
  },
  {
    id: 'credit-ds',
    title: 'Data Scientist',
    resumeTitle: 'Data Scientist',
    seniority: 'Senior',
    years: 5,
    domain: 'Credit Risk / Fintech',
    domainPhrase: 'credit risk',
    skills: ['python', 'sql', 'xgboost', 'lightgbm', 'calibration', 'credit risk', 'a/b testing', 'aws'],
  },
  {
    id: 'healthcare-ml',
    title: 'Machine Learning Engineer',
    resumeTitle: 'Machine Learning Engineer',
    seniority: 'Mid',
    years: 4,
    domain: 'Healthcare / Clinical',
    domainPhrase: 'clinical data',
    skills: ['python', 'pytorch', 'nlp', 'hipaa', 'mlops', 'docker', 'gcp'],
  },
  {
    id: 'cv-ml',
    title: 'Computer Vision Engineer',
    resumeTitle: 'Computer Vision Engineer',
    seniority: 'Mid',
    years: 4,
    domain: 'Computer Vision / Logistics',
    domainPhrase: 'computer vision',
    skills: ['python', 'pytorch', 'computer vision', 'embeddings', 'docker', 'aws', 'tensorflow'],
  },
  {
    id: 'platform-ml',
    title: 'Machine Learning Platform Engineer',
    resumeTitle: 'Machine Learning Platform Engineer',
    seniority: 'Senior',
    years: 5,
    domain: 'ML Platform / Infrastructure',
    domainPhrase: 'ML platform',
    skills: ['python', 'kubernetes', 'docker', 'terraform', 'mlflow', 'mlops', 'aws', 'feature stores'],
  },
  {
    id: 'applied-ranking',
    title: 'Applied Scientist',
    resumeTitle: 'Applied Scientist',
    seniority: 'Senior',
    years: 6,
    domain: 'Search / Marketplace',
    domainPhrase: 'search relevance',
    skills: ['python', 'pytorch', 'ranking', 'retrieval', 'nlp', 'llm', 'a/b testing', 'sql'],
  },
  {
    id: 'product-ml',
    title: 'Software Engineer, ML',
    resumeTitle: 'Software Engineer',
    seniority: 'Senior',
    years: 6,
    domain: 'Developer Tools / SaaS',
    domainPhrase: 'developer tools',
    skills: ['typescript', 'go', 'python', 'fastapi', 'docker', 'kubernetes', 'aws', 'sql'],
  },
  {
    id: 'junior-ml',
    title: 'Machine Learning Engineer',
    resumeTitle: 'Machine Learning Engineer',
    seniority: 'Junior',
    years: 2,
    domain: 'Analytics / SaaS',
    domainPhrase: 'analytics products',
    skills: ['python', 'scikit-learn', 'sql', 'docker', 'fastapi', 'aws'],
  },
  {
    id: 'principal-search',
    title: 'Machine Learning Engineer',
    resumeTitle: 'Machine Learning Engineer',
    seniority: 'Principal',
    years: 10,
    domain: 'Search / Advertising',
    domainPhrase: 'search relevance',
    skills: ['python', 'pytorch', 'ranking', 'retrieval', 'llm', 'mlops', 'kubernetes', 'gcp'],
  },
  {
    id: 'data-ml',
    title: 'Data Engineer, ML',
    resumeTitle: 'Data Engineer',
    seniority: 'Senior',
    years: 5,
    domain: 'Data Platform / Cloud',
    domainPhrase: 'data platform',
    skills: ['python', 'spark', 'sql', 'aws', 'docker', 'terraform', 'feature stores', 'mlflow'],
  },
  {
    id: 'ai-product',
    title: 'AI Product Engineer',
    resumeTitle: 'Software Engineer',
    seniority: 'Mid',
    years: 3,
    domain: 'Developer Tools / AI',
    domainPhrase: 'developer tools',
    skills: ['typescript', 'python', 'llm', 'rag', 'fastapi', 'embeddings', 'docker', 'aws'],
  },
  {
    id: 'research-nlp',
    title: 'Research Engineer',
    resumeTitle: 'Applied Scientist',
    seniority: 'Mid',
    years: 4,
    domain: 'Research / NLP',
    domainPhrase: 'research',
    skills: ['python', 'pytorch', 'nlp', 'llm', 'embeddings', 'tensorflow', 'sql'],
  },
  {
    id: 'fraud-ml',
    title: 'Machine Learning Engineer',
    resumeTitle: 'Machine Learning Engineer',
    seniority: 'Senior',
    years: 5,
    domain: 'Risk / Fraud',
    domainPhrase: 'fraud detection',
    skills: ['python', 'sql', 'xgboost', 'calibration', 'a/b testing', 'aws', 'docker', 'credit risk'],
  },
  {
    id: 'mlops',
    title: 'MLOps Engineer',
    resumeTitle: 'MLOps Engineer',
    seniority: 'Senior',
    years: 6,
    domain: 'ML Platform / Cloud',
    domainPhrase: 'ML platform',
    skills: ['python', 'kubernetes', 'terraform', 'mlflow', 'mlops', 'aws', 'docker', 'feature stores'],
  },
  {
    id: 'search-eng',
    title: 'Search Engineer',
    resumeTitle: 'Search Engineer',
    seniority: 'Senior',
    years: 5,
    domain: 'Search / E-commerce',
    domainPhrase: 'search relevance',
    skills: ['python', 'typescript', 'search', 'ranking', 'retrieval', 'embeddings', 'sql', 'aws'],
  },
  {
    id: 'healthcare-nlp',
    title: 'NLP Engineer',
    resumeTitle: 'NLP Engineer',
    seniority: 'Mid',
    years: 4,
    domain: 'Healthcare / NLP',
    domainPhrase: 'clinical data',
    skills: ['python', 'nlp', 'llm', 'rag', 'hipaa', 'pytorch', 'fastapi', 'gcp'],
  },
  {
    id: 'marketing-ds',
    title: 'Data Scientist',
    resumeTitle: 'Data Scientist',
    seniority: 'Senior',
    years: 7,
    domain: 'Marketing / Advertising',
    domainPhrase: 'marketing measurement',
    skills: ['python', 'sql', 'a/b testing', 'calibration', 'lightgbm', 'spark', 'aws'],
  },
  {
    id: 'recsys-eng',
    title: 'Machine Learning Engineer',
    resumeTitle: 'Machine Learning Engineer',
    seniority: 'Senior',
    years: 5,
    domain: 'Search / Recommendations',
    domainPhrase: 'recommendation systems',
    skills: ['python', 'pytorch', 'retrieval', 'ranking', 'embeddings', 'feature stores', 'kubernetes', 'gcp'],
  },
]

const SENIORITY_LABELS = ['Junior', 'Mid', 'Senior', 'Staff', 'Principal']
const SENIORITY_RANK = {
  Intern: 0,
  Junior: 1,
  Mid: 2,
  Senior: 3,
  Lead: 4,
  Staff: 4,
  Principal: 5,
}

const COMPANIES = [
  'Northstar Labs',
  'Tidewater Systems',
  'Harborline',
  'Blue Mesa Data',
  'Kestrel Works',
  'Driftwood AI',
  'Meridian Stack',
  'Cinder Bay',
  'Longitude Health',
  'Quarry Analytics',
  'Aster & Pine',
  'Fathom Commerce',
  'Juniper Ridge',
  'Sable Systems',
  'Copperline',
  'Nightjar',
  'Beacon Fold',
  'Trestle Cloud',
  'Marlin Metrics',
  'Orchard Signal',
]

const LOCATIONS = [
  'Remote (US)',
  'New York, NY',
  'Seattle, WA',
  'San Francisco, CA',
  'Austin, TX',
  'Boston, MA',
  'Chicago, IL',
  'Denver, CO',
]

const NAMES = [
  'Alex Rowe',
  'Jordan Lee',
  'Casey Rivera',
  'Taylor Brooks',
  'Morgan Chen',
  'Riley Patel',
  'Avery Kim',
  'Cameron Hale',
  'Drew Nakamura',
  'Quinn Foster',
  'Reese Walker',
  'Skyler Grant',
  'Parker Singh',
  'Emerson Reed',
  'Rowan Ellis',
  'Sage Turner',
  'Blake Hoffman',
  'Dakota Shah',
  'Hayden Price',
  'Kendall Ortiz',
]

const UNIVERSITIES = [
  'State University',
  'Riverside Institute of Technology',
  'North Coast University',
  'Lakeside College',
  'Cedar Valley University',
]

const UNRELATED_SKILLS = ['Excel', 'mentoring', 'technical writing', 'stakeholder communication']
const OVERLAP_BANDS = [0, 0.15, 0.3, 0.45, 0.6, 0.75, 0.9, 1.0]

// ---------------------------------------------------------------------------
// Synthetic job and resume construction
// ---------------------------------------------------------------------------

function makeJob(rng, template, groupIndex) {
  const templateRank = SENIORITY_RANK[template.seniority] ?? 2
  const rank = clamp(templateRank + pick(rng, [-1, 0, 0, 0, 1]), 1, 5)
  const seniority = SENIORITY_LABELS[rank - 1]
  const years = clamp(template.years + (rank - templateRank) * 2 + randInt(rng, -1, 2), 1, 15)
  const skills = shuffle(rng, template.skills).slice(
    0,
    Math.max(5, template.skills.length - randInt(rng, 0, 2)),
  )
  const company = pick(rng, COMPANIES)
  const location = pick(rng, LOCATIONS)
  const title = `${seniority === 'Mid' ? '' : seniority} ${template.title}`.trim()
  const skillList = skills.map((skill) => SKILLS[skill].label).join(', ')
  const description = [
    `${company} is hiring a ${title} to own ${template.domain.toLowerCase()} systems.`,
    '',
    'What you will do',
    `- Build and ship ${skillList} systems that hold up under real traffic.`,
    '- Partner with product and design to turn ambiguous problems into measurable outcomes.',
    '- Own evaluation, monitoring, and the on-call contract for what you ship.',
    '',
    'What we are looking for',
    `- ${years}+ years of hands-on experience building software or models.`,
    `- Direct experience with ${skillList}.`,
    '- Evidence of production ownership, not only notebooks or coursework.',
    '- Clear written communication and a bias toward shipping.',
    '',
    `${company} is an equal-opportunity employer. ${location}.`,
  ].join('\n')

  return {
    id: `job-${String(groupIndex + 1).padStart(3, '0')}`,
    company,
    title,
    location,
    type: 'Full-time',
    seniority,
    domain: template.domain,
    posted: '2026-10-01',
    salary: '',
    description,
    skills,
    template: template.id,
    years,
  }
}

function makeResume(rng, job, template, variant, groupIndex) {
  const band = OVERLAP_BANDS[variant % OVERLAP_BANDS.length]
  const overlap = clamp(band + (rng() - 0.5) * 0.16, 0, 1)
  let matched = job.skills.filter(() => rng() < overlap)

  // Keep the tails of the distribution populated. Without this nudge a band
  // of 0.9 can still produce a resume with no matched skill by chance.
  if (matched.length === 0 && overlap >= 0.75) {
    matched = [job.skills[randInt(rng, 0, job.skills.length - 1)]]
  }
  if (matched.length === job.skills.length && overlap < 0.9) {
    matched = matched.slice(0, Math.max(1, matched.length - 1))
  }
  matched = shuffle(rng, matched)

  const jobRank = SENIORITY_RANK[job.seniority] ?? 2
  const resumeRank = clamp(jobRank + pick(rng, [-1, 0, 0, 0, 1]), 1, 5)
  const years = clamp(job.years + pick(rng, [-4, -2, -1, 0, 0, 1, 2, 4]), 0, 15)
  const domainMatch = rng() < 0.65
  const production = rng() < 0.75

  const name = pick(rng, NAMES)
  const emailLocal = name.toLowerCase().replace(/[^a-z]+/g, '.')
  const email = `${emailLocal}@example.com`
  const phone = `+1 555 ${String(100 + (groupIndex % 800)).padStart(3, '0')}-${String(
    1000 + variant,
  ).slice(-4)}`

  const rankLabel = resumeRank === 2 ? '' : SENIORITY_LABELS[resumeRank - 1]
  const roleTitle = `${rankLabel} ${template.resumeTitle}`.trim()
  // Do not put "Junior" in a mid-level candidate's previous title: the scorer
  // reads the whole document, so that word would drag the inferred seniority
  // down even though the current title is mid-level.
  const previousRankLabel = resumeRank <= 2 ? '' : SENIORITY_LABELS[resumeRank - 2]
  const previousTitle = `${previousRankLabel} ${template.resumeTitle}`.trim()
  const domainLine = domainMatch ? template.domainPhrase : 'enterprise software'
  const yearsLine = years > 0 ? `${years}+ years of experience` : 'early-career experience'

  const endYear = 2026
  const startYear = Math.max(2008, endYear - Math.max(1, years))
  const previousStart = Math.max(2005, startYear - randInt(rng, 2, 4))
  const currentCompany = pick(rng, COMPANIES)
  const previousCompany = pick(rng, COMPANIES)

  const bullets = []
  const evidenceTarget = matched.length
    ? Math.max(1, Math.ceil(matched.length * (0.55 + rng() * 0.45)))
    : 0
  for (const skill of matched.slice(0, evidenceTarget)) {
    bullets.push(pick(rng, SKILLS[skill].evidence))
  }

  if (production) {
    bullets.push(
      pick(rng, [
        'Shipped the service to production and owned releases, rollback, and on-call.',
        'Took the system to production with dashboards, alerts, and a documented rollback path.',
      ]),
    )
  } else {
    bullets.push('Built services used by internal teams, with clear ownership of releases and incidents.')
  }

  bullets.push('Partnered with product, design, and data teams to scope work and measure outcomes.')
  if (rng() < 0.7) {
    bullets.push('Reduced p95 latency by 28% and increased conversion by 4.1% in a measured rollout.')
  }

  // Deliberately collision-shaped words. "storage" is not RAG, "research" is
  // not search, "algorithm" is not Go, "partner" is not NER, "philosophy" is
  // not HIPAA, "reactive" is not React, and "specs" is not ECS. The scorer's
  // whole-term boundary is what keeps these out; the model should learn the
  // same distinction rather than a substring shortcut.
  if (!job.domain.toLowerCase().includes('research') && rng() < 0.65) {
    bullets.push(
      'Worked across storage, research, algorithms, partner integrations, specs, philosophy, reactive dashboards, and average latency reviews.',
    )
  }

  const shuffledBullets = shuffle(rng, bullets)
  const skillsLine = [
    ...new Set([...matched.map((skill) => SKILLS[skill].label), ...UNRELATED_SKILLS]),
  ].join(', ')

  const text = [
    name,
    `${email} | ${phone} | linkedin.com/in/synthetic-profile`,
    '',
    'SUMMARY',
    `${roleTitle} with ${yearsLine} building ${domainLine} systems.`,
    '',
    'EXPERIENCE',
    `${currentCompany} - ${roleTitle} | ${startYear} - Present`,
    ...shuffledBullets.map((bullet) => `- ${bullet}`),
    '',
    `${previousCompany} - ${previousTitle} | ${previousStart} - ${startYear}`,
    '- Built internal tools and supported the team data workflows.',
    '- Reviewed designs and helped teammates debug model and data issues.',
    '',
    'SKILLS',
    skillsLine,
    '',
    'EDUCATION',
    `B.S. in Computer Science, ${pick(rng, UNIVERSITIES)}, ${previousStart - 4}`,
  ].join('\n')

  return {
    name: `Synthetic resume - ${name}`,
    text,
  }
}

function jobText(job) {
  return [
    job.title,
    `${job.company} - ${job.location}`,
    `${job.seniority} | ${job.domain}`,
    '',
    job.description,
  ].join('\n')
}

// ---------------------------------------------------------------------------
// Generation
// ---------------------------------------------------------------------------

function buildRows(evaluateResume) {
  const rows = []

  for (let groupIndex = 0; groupIndex < groups; groupIndex += 1) {
    const template = TEMPLATES[groupIndex % TEMPLATES.length]
    const jobRng = mulberry32(seed + groupIndex * 7919)
    const job = makeJob(jobRng, template, groupIndex)
    const split = groupIndex % 10 < 8 ? 'train' : groupIndex % 10 === 8 ? 'val' : 'test'

    for (let variant = 0; variant < variants; variant += 1) {
      const rng = mulberry32(seed + groupIndex * 104729 + variant * 1543)
      const resume = makeResume(rng, job, template, variant, groupIndex)
      const report = evaluateResume({
        resumeText: resume.text,
        resumeName: resume.name,
        job,
      })

      rows.push({
        id: `${job.id}-v${String(variant + 1).padStart(2, '0')}`,
        group: job.id,
        split,
        source: 'synthetic',
        generator: 'ml/generate_dataset.mjs',
        template: template.id,
        variant,
        resume: resume.text,
        resume_name: resume.name,
        job,
        job_text: jobText(job),
        label: report.overall,
        verdict: report.verdict,
        confidence: report.confidence,
        label_axes: Object.fromEntries(report.axes.map((axis) => [axis.key, axis.score])),
        keyword_status: Object.fromEntries(
          report.keywords.map((keyword) => [keyword.term, keyword.status]),
        ),
        missing_skills: report.keywords
          .filter((keyword) => keyword.status === 'missing')
          .map((keyword) => keyword.term),
      })
    }
  }

  return rows
}

function countBy(rows, key) {
  return rows.reduce((counts, row) => {
    counts[row[key]] = (counts[row[key]] ?? 0) + 1
    return counts
  }, {})
}

function summarizeLabels(rows) {
  const values = rows.map((row) => row.label)
  return {
    min: Math.min(...values),
    max: Math.max(...values),
    mean: Number((values.reduce((sum, value) => sum + value, 0) / values.length).toFixed(3)),
  }
}

async function main() {
  const server = await createServer({
    root,
    configFile: join(root, 'vite.config.ts'),
    server: { middlewareMode: true },
    appType: 'custom',
    logLevel: 'error',
  })

  let rows
  try {
    const { evaluateResume } = await server.ssrLoadModule('/src/lib/evaluate.ts')
    rows = buildRows(evaluateResume)
  } finally {
    await server.close()
  }

  mkdirSync(dirname(outPath), { recursive: true })
  writeFileSync(outPath, `${rows.map((row) => JSON.stringify(row)).join('\n')}\n`, 'utf8')

  const metadata = {
    generator: 'ml/generate_dataset.mjs',
    generated_at: new Date().toISOString(),
    seed,
    groups,
    variants,
    rows: rows.length,
    splits: countBy(rows, 'split'),
    label: summarizeLabels(rows),
    label_source: 'src/lib/evaluate.ts overall',
    source: 'synthetic templates; no customer, account, tracker, or real-person data',
    split_policy: 'by job group; 80/10/10 by group index',
    model_input: 'resume text + job_text',
  }
  const metaPath = outPath.replace(/\.jsonl$/i, '') + '.meta.json'
  writeFileSync(metaPath, `${JSON.stringify(metadata, null, 2)}\n`, 'utf8')

  console.log(`Wrote ${rows.length} rows to ${outPath}`)
  console.log(`Wrote metadata to ${metaPath}`)
  console.log(
    `Splits: ${Object.entries(metadata.splits)
      .map(([name, count]) => `${name}=${count}`)
      .join(' ')}`,
  )
  console.log(
    `Labels: min=${metadata.label.min} max=${metadata.label.max} mean=${metadata.label.mean}`,
  )
}

main().catch((error) => {
  console.error(error)
  process.exit(1)
})
