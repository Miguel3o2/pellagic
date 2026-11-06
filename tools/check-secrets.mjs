// Scans the working tree for things that look like credentials.
//
// This is the cheap half of secret hygiene, and it is worth having because the
// expensive half — rotating a leaked mail password — only happens after someone
// notices. It reads files rather than git history, on purpose: a secret that was
// committed and then deleted is still in the history, and this tool would rather
// say what is in front of you than imply history has been checked.
//
//     node tools/check-secrets.mjs
//
// Exit code 1 means something matched. It is a heuristic, so a match is a
// question, not a verdict — but the answer should be "that is a placeholder",
// and placeholders belong in ALLOWED below so the next run is quiet.
//
// One class of file is treated differently, and deliberately. A file like
// `java-backend/.env` is *for* holding a secret; reporting the secret inside it
// every run would train everyone to ignore the output, which is worse than not
// having the check. What can actually go wrong with those files is that they stop
// being ignored — and that is what gets checked instead, against the real
// `.gitignore` and `.dockerignore` rules.

import { readdirSync, readFileSync, statSync, existsSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { dirname, join, relative, sep } from 'node:path'

const here = dirname(fileURLToPath(import.meta.url))
const root = join(here, '..')

const SKIP_DIRS = new Set([
  'node_modules', '.git', 'dist', 'target', 'data', 'coverage', '.vite',
  // Python virtualenvs are dependencies, not source. Walking them makes the
  // scan take minutes and finds only third-party code.
  '.venv', '.venv-ml', 'venv', '__pycache__',
])
const SKIP_EXTENSIONS = new Set([
  '.png', '.jpg', '.jpeg', '.gif', '.webp', '.ico', '.woff', '.woff2', '.ttf', '.otf',
  '.pdf', '.docx', '.doc', '.zip', '.jar', '.class', '.map', '.lock',
])
const MAX_FILE_BYTES = 2 * 1024 * 1024

/**
 * Also the list of files whose *contents* are not scanned: see the note at the
 * top. `.env.example` is excluded because it is the one meant to be committed,
 * and it is still scanned like any other file.
 */
function isLocalSecretFile(name) {
  // Any `*.example` file is a template meant to be committed, even when it
  // follows the `.env.*` naming convention. A filled copy is still treated as
  // a secret file.
  return !name.endsWith('.example') && (name === '.env' || name.startsWith('.env.'))
}

/**
 * Values that are deliberately not secret and are already all over the
 * repository. Keeping them here is what makes the check usable: without an
 * allow-list, every run reports the test fixtures and nobody reads the output.
 */
const ALLOWED = [
  'dev-only-insecure-secret-change-me-1234567890',
  'test-only-secret-long-enough-for-hs256-signing-here',
  'change-me',
  'your-',
  'example',
  'placeholder',
  '<',
  '${',
  'process.env',
]

const RULES = [
  {
    name: 'Groq / OpenAI API key',
    pattern: /\b(gsk_|sk-proj-|sk-ant-|sk-or-v1-)[A-Za-z0-9_\-]{16,}/g,
  },
  {
    name: 'OpenAI-style key assigned to a variable',
    pattern: /\bOPENAI_API_KEY\s*[:=]\s*["']?sk-[A-Za-z0-9]{20,}/g,
  },
  {
    name: 'Google API key',
    pattern: /\bAIza[0-9A-Za-z_\-]{30,}/g,
  },
  {
    name: 'AWS access key id',
    pattern: /\b(AKIA|ASIA)[0-9A-Z]{16}\b/g,
  },
  {
    name: 'GitHub token',
    pattern: /\b(ghp|gho|ghu|ghs|ghr)_[A-Za-z0-9]{30,}\b/g,
  },
  {
    name: 'Slack token',
    pattern: /\bxox[abprs]-[A-Za-z0-9-]{10,}/g,
  },
  {
    name: 'Private key block',
    pattern: /-----BEGIN (RSA |EC |OPENSSH |PGP )?PRIVATE KEY-----/g,
  },
  {
    name: 'Google OAuth client secret',
    pattern: /\bGOCSPX-[A-Za-z0-9_\-]{10,}/g,
  },
  {
    name: 'Stripe secret key',
    pattern: /\b(?:sk|rk)_(?:live|test)_[A-Za-z0-9]{16,}/g,
  },
  {
    name: 'Stripe webhook secret',
    pattern: /\bwhsec_[A-Za-z0-9]{16,}/g,
  },
  {
    name: 'JWT secret set to a literal',
    pattern: /\bjwt[._-]?secret\s*[:=]\s*["']?[A-Za-z0-9_\-]{24,}/gi,
  },
  {
    name: 'Spring datasource password set to a literal',
    pattern: /spring\.datasource\.password\s*[:=]\s*(?!\s*$)\S+/gi,
  },
  {
    name: 'Mail password set to a literal',
    pattern: /(spring\.mail\.password|MAIL_PASSWORD|SMTP_PASSWORD)\s*[:=]\s*["']?[^\s"']{6,}/gi,
  },
]

function walk(dir, files = []) {
  for (const entry of readdirSync(dir)) {
    if (SKIP_DIRS.has(entry)) continue
    const full = join(dir, entry)
    let info
    try {
      info = statSync(full)
    } catch {
      continue
    }
    if (info.isDirectory()) {
      walk(full, files)
    } else if (info.isFile()) {
      const dot = entry.lastIndexOf('.')
      const extension = dot === -1 ? '' : entry.slice(dot).toLowerCase()
      if (SKIP_EXTENSIONS.has(extension)) continue
      if (info.size > MAX_FILE_BYTES) continue
      files.push(full)
    }
  }
  return files
}

function isAllowed(line) {
  return ALLOWED.some((token) => line.includes(token))
}

// --- ignore-rule checking ---------------------------------------------------
//
// A deliberately small matcher. It does not implement the whole gitignore
// grammar; it handles the shapes that matter here — a bare name, a name with a
// `*`, and a `!` negation — and anything it cannot parse simply fails to match,
// which turns into a reported finding rather than a silent pass.

function ignorePatternToRegExp(pattern) {
  const escaped = pattern
    .replace(/[.+^${}()|[\]\\]/g, '\\$&')
    .replace(/\*/g, '.*')
    .replace(/\?/g, '.')
  return new RegExp(`^${escaped}$`)
}

/** Whether a file name is ignored by the lines of an ignore file. */
function isIgnored(name, patterns) {
  let ignored = false
  for (const line of patterns) {
    const trimmed = line.trim()
    if (trimmed === '' || trimmed.startsWith('#')) continue

    const negated = trimmed.startsWith('!')
    const pattern = (negated ? trimmed.slice(1) : trimmed)
      .replace(/^\//, '')
      .replace(/\/$/, '')

    // Only single-segment patterns are considered: the local secret files live
    // at a known depth, and a pattern containing `/` is about a directory.
    if (pattern.includes('/')) continue
    if (ignorePatternToRegExp(pattern).test(name)) {
      ignored = !negated
    }
  }
  return ignored
}

function ignorePatternsIn(file) {
  if (!existsSync(file)) return []
  return readFileSync(file, 'utf8').split(/\r?\n/)
}

const findings = []

// --- scan file contents -----------------------------------------------------

const localSecretFiles = []

for (const file of walk(root)) {
  const name = file.slice(file.lastIndexOf(sep) + 1)
  const shown = relative(root, file).split(sep).join('/')

  if (isLocalSecretFile(name)) {
    localSecretFiles.push({ file, name, shown })
    continue
  }

  let content
  try {
    content = readFileSync(file, 'utf8')
  } catch {
    continue // binary, or not readable as text
  }
  // A cheap heuristic: a NUL byte means it is not a source file.
  if (content.includes('\u0000')) continue

  const lines = content.split(/\r?\n/)
  lines.forEach((line, index) => {
    if (isAllowed(line)) return
    for (const rule of RULES) {
      rule.pattern.lastIndex = 0
      if (rule.pattern.test(line)) {
        findings.push({
          file: shown,
          line: index + 1,
          rule: rule.name,
          // Never echo the value itself into a log or a transcript.
          preview: line.trim().slice(0, 60).replace(/[A-Za-z0-9_\-]{12,}/g, '***'),
        })
      }
    }
  })
}

// --- every local secret file has to actually be ignored ----------------------

const rootGitignore = ignorePatternsIn(join(root, '.gitignore'))
const dockerignore = ignorePatternsIn(join(root, '.dockerignore'))

for (const { file, name, shown } of localSecretFiles) {
  const nearGitignore = [
    ...ignorePatternsIn(join(dirname(file), '.gitignore')),
    ...rootGitignore,
  ]

  if (!isIgnored(name, nearGitignore)) {
    findings.push({
      file: shown,
      line: 1,
      rule: 'Local secret file is not git-ignored',
      preview: `${name} is not matched by any .gitignore rule, so it would be committed`,
    })
  }

  if (!isIgnored(name, dockerignore)) {
    findings.push({
      file: shown,
      line: 1,
      rule: 'Local secret file is not excluded from the image',
      preview: `${name} is not matched by any .dockerignore rule, so it would ship inside the container`,
    })
  }
}

// --- report -----------------------------------------------------------------

if (findings.length === 0) {
  console.log('No credentials found in the working tree.')
  if (localSecretFiles.length > 0) {
    const names = localSecretFiles.map((entry) => entry.shown).join(', ')
    console.log(`Ignored local secret file(s), contents not scanned: ${names}`)
  }
} else {
  console.log(`Possible credentials (${findings.length}):\n`)
  for (const finding of findings) {
    console.log(`  ${finding.file}:${finding.line}  ${finding.rule}`)
    console.log(`      ${finding.preview}`)
  }
  console.log('\nA match is a question, not a verdict. If it is a placeholder, add it')
  console.log('to ALLOWED in tools/check-secrets.mjs so the next run is quiet.')
  process.exitCode = 1
}
