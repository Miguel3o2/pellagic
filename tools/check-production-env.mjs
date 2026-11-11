// Preflight for a production environment file.
//
//     npm run check:production-env -- .env.production
//
// This catches the mistakes that are cheap to fix on a laptop and expensive to
// discover after a deploy: the public JWT placeholder, an H2 datasource, a
// console-only mail path, a localhost origin, or a half-configured Stripe set.
// It does not replace the backend's ProductionGuard; it runs before the image
// is built and also covers the build-time VITE_* values the backend cannot see.
//
// Secrets are never printed. The output names the variable, not its value.

import { existsSync, readFileSync } from 'node:fs'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'

const DEV_JWT_SECRET = 'dev-only-insecure-secret-change-me-1234567890'
const PLACEHOLDER = /(^|[/._-])(example|change-?me|placeholder|your-|replace-?me|\.\.\.)([/._-]|$)/i

const STRIPE_KEYS = [
  'STRIPE_SECRET_KEY',
  'STRIPE_WEBHOOK_SECRET',
  'STRIPE_STARTER_MONTHLY_PRICE_ID',
  'STRIPE_STARTER_ANNUAL_PRICE_ID',
  'STRIPE_PRO_MONTHLY_PRICE_ID',
  'STRIPE_PRO_ANNUAL_PRICE_ID',
]

/** Compare URLs as origins, so a trailing slash does not look like a mismatch. */
function originOf(value) {
  try {
    return new URL(String(value)).origin
  } catch {
    return String(value).replace(/\/+$/, '')
  }
}

/** Parse a dotenv-shaped file. Comments, blanks, `export`, and quotes are handled. */
export function parseEnv(text) {
  const values = new Map()
  for (const raw of String(text).split(/\r?\n/)) {
    const line = raw.trim()
    if (!line || line.startsWith('#')) continue
    const withoutExport = line.startsWith('export ') ? line.slice(7).trim() : line
    const eq = withoutExport.indexOf('=')
    if (eq === -1) continue
    const key = withoutExport.slice(0, eq).trim()
    if (!/^[A-Za-z_][A-Za-z0-9_]*$/.test(key)) continue
    let value = withoutExport.slice(eq + 1).trim()
    if (
      (value.startsWith('"') && value.endsWith('"')) ||
      (value.startsWith("'") && value.endsWith("'"))
    ) {
      value = value.slice(1, -1)
    }
    values.set(key, value)
  }
  return values
}

/**
 * The legal pages ship as part of the site, so a bracketed placeholder is a
 * production defect, not a TODO. These are the values only the operator and
 * counsel can supply.
 */
const LEGAL_PLACEHOLDER =
  /\[(company legal name|registered address|postal address|legal contact email|privacy contact email|representative name and address|currency|jurisdiction|liability floor|venue)\]/gi

/** Return the legal placeholders still present in the two legal pages. */
export function findLegalPlaceholders(directory) {
  const found = new Set()
  for (const file of ['Terms.tsx', 'Privacy.tsx']) {
    const path = join(directory, file)
    if (!existsSync(path)) continue
    const text = readFileSync(path, 'utf8')
    for (const match of text.matchAll(LEGAL_PLACEHOLDER)) {
      found.add(match[0])
    }
  }
  return [...found]
}

/**
 * Check a parsed environment. Returns failures (exit non-zero) and warnings
 * (visible but not fatal). Pure, so the test can exercise it without files.
 */
export function checkEnv(values) {
  const failures = []
  const warnings = []
  const get = (key) => String(values.get(key) ?? '').trim()
  const fail = (message) => failures.push(message)
  const warn = (message) => warnings.push(message)
  const require = (key, reason) => {
    if (!get(key)) fail(`${key} is required (${reason}).`)
  }
  const requireHttps = (key) => {
    const value = get(key)
    if (!value) {
      fail(`${key} is required.`)
      return
    }
    if (!value.startsWith('https://')) fail(`${key} must start with https:// in production.`)
    if (/localhost|127\.0\.0\.1|0\.0\.0\.0/i.test(value)) {
      fail(`${key} still points at localhost.`)
    }
    if (PLACEHOLDER.test(value)) warn(`${key} looks like a placeholder.`)
  }

  if (get('SPRING_PROFILES_ACTIVE') !== 'prod') {
    fail('SPRING_PROFILES_ACTIVE must be prod.')
  }
  if (/^true$/i.test(get('APP_ALLOW_UNSAFE_PRODUCTION'))) {
    fail('APP_ALLOW_UNSAFE_PRODUCTION must not be true in a real deployment.')
  }

  const jwt = get('JWT_SECRET')
  if (!jwt) {
    fail('JWT_SECRET is required.')
  } else if (jwt === DEV_JWT_SECRET) {
    fail('JWT_SECRET is the placeholder committed to the repository.')
  } else if (Buffer.byteLength(jwt, 'utf8') < 32) {
    fail('JWT_SECRET must be at least 32 bytes.')
  } else if (PLACEHOLDER.test(jwt)) {
    warn('JWT_SECRET looks like a placeholder; make sure it is random.')
  }

  const datasource = get('SPRING_DATASOURCE_URL')
  if (!datasource) {
    fail('SPRING_DATASOURCE_URL is required.')
  } else if (!datasource.startsWith('jdbc:postgresql://')) {
    fail('SPRING_DATASOURCE_URL must be PostgreSQL; the embedded H2 file is refused in production.')
  } else {
    const host = datasource.slice('jdbc:postgresql://'.length).split(/[/:?]/)[0]
    const localHost = /^(localhost|127\.0\.0\.1|db|postgres)$/i.test(host)
    if (!localHost && !/[?&]sslmode=/.test(datasource)) {
      warn('SPRING_DATASOURCE_URL has no sslmode; most managed PostgreSQL providers require TLS. Add ?sslmode=require if your provider does not enforce it.')
    }
  }
  require('SPRING_DATASOURCE_USERNAME', 'database user')
  require('SPRING_DATASOURCE_PASSWORD', 'database password')

  requireHttps('APP_FRONTEND_URL')
  const origins = get('APP_ALLOWED_ORIGINS')
    .split(',')
    .map((origin) => origin.trim())
    .filter(Boolean)
  if (origins.length === 0) {
    fail('APP_ALLOWED_ORIGINS is required.')
  }
  for (const origin of origins) {
    if (!origin.startsWith('https://')) {
      fail(`APP_ALLOWED_ORIGINS entry "${origin}" must start with https://.`)
    }
    if (/localhost|127\.0\.0\.1|0\.0\.0\.0/i.test(origin)) {
      fail(`APP_ALLOWED_ORIGINS entry "${origin}" points at localhost.`)
    }
  }
  const frontendOrigin = originOf(get('APP_FRONTEND_URL'))
  if (frontendOrigin.startsWith('https://') && origins.length > 0) {
    const allowed = origins.map(originOf)
    if (!allowed.includes(frontendOrigin)) {
      fail(`APP_ALLOWED_ORIGINS must include APP_FRONTEND_URL (${frontendOrigin}).`)
    }
  }

  const provider = get('MAIL_PROVIDER').toLowerCase()
  const sendgrid = get('SENDGRID_API_KEY')
  const postmark = get('POSTMARK_SERVER_TOKEN')
  const smtpHost = get('SPRING_MAIL_HOST')
  if (provider === 'sendgrid') {
    if (!sendgrid) fail('MAIL_PROVIDER=sendgrid requires SENDGRID_API_KEY.')
  } else if (provider === 'postmark') {
    if (!postmark) fail('MAIL_PROVIDER=postmark requires POSTMARK_SERVER_TOKEN.')
  } else if (provider === 'smtp') {
    if (!smtpHost) fail('MAIL_PROVIDER=smtp requires SPRING_MAIL_HOST.')
  } else if (provider === 'console') {
    fail('MAIL_PROVIDER=console is refused in production; configure a real provider or SMTP.')
  } else if (provider) {
    fail(`MAIL_PROVIDER="${provider}" is not supported.`)
  } else if (!sendgrid && !postmark && !smtpHost) {
    fail('No mail path is configured: set MAIL_PROVIDER with a credential, or SPRING_MAIL_HOST for SMTP.')
  }
  if (smtpHost) {
    require('SPRING_MAIL_PORT', 'SMTP port')
    require('SPRING_MAIL_USERNAME', 'SMTP user')
    require('SPRING_MAIL_PASSWORD', 'SMTP password')
  }
  const mailFrom = get('MAIL_FROM')
  if (!mailFrom) {
    fail('MAIL_FROM is required (sender address).')
  } else if (!/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(mailFrom)) {
    fail('MAIL_FROM must be a valid email address.')
  } else if (mailFrom.toLowerCase().endsWith('@pelagic.local')) {
    fail('MAIL_FROM is still the local default; use a verified address on the sending domain.')
  } else if (PLACEHOLDER.test(mailFrom)) {
    warn('MAIL_FROM looks like a placeholder; make sure the domain is verified with your mail provider.')
  }

  const allowedDomains = get('SIGNUP_ALLOWED_DOMAINS')
  if (!allowedDomains) {
    warn('SIGNUP_ALLOWED_DOMAINS is empty, so any mailbox can sign up.')
  } else if (allowedDomains.toLowerCase() === 'gmail.com,googlemail.com') {
    warn('SIGNUP_ALLOWED_DOMAINS is Gmail-only; widen it for a general launch.')
  }

  require('TERMS_VERSION', 'terms version recorded at signup')

  const configuredStripe = STRIPE_KEYS.filter((key) => get(key))
  if (configuredStripe.length > 0 && configuredStripe.length < STRIPE_KEYS.length) {
    for (const key of STRIPE_KEYS) {
      if (!get(key)) fail(`${key} is required when any Stripe value is set.`)
    }
  } else if (configuredStripe.length === 0) {
    warn('Stripe is not configured; the pricing page will report billing as disconnected.')
  }
  const stripeSecret = get('STRIPE_SECRET_KEY')
  if (stripeSecret.startsWith('sk_test_')) {
    warn('STRIPE_SECRET_KEY is a test key; live checkout will not work until the live key is set.')
  } else if (stripeSecret && !/^(sk|rk)_(live|test)_/.test(stripeSecret)) {
    warn('STRIPE_SECRET_KEY does not look like a Stripe secret or restricted key.')
  }

  if (!get('OPENAI_API_KEY')) {
    warn('OPENAI_API_KEY is empty; the AI editor and suggestions stay disabled.')
  }

  // The application composer is a separate switch from the AI editor. It is off
  // by default, and an enabled composer with no provider or key would fail at
  // the first application instead of at deploy time.
  const composerEnabled = /^(true|1|yes|on)$/i.test(get('APP_COMPOSER_ENABLED'))
  if (composerEnabled) {
    const composerProvider = get('APP_COMPOSER_PROVIDER').toLowerCase()
    if (!composerProvider || composerProvider === 'none') {
      fail('APP_COMPOSER_ENABLED is true but APP_COMPOSER_PROVIDER is none; set provider=openai or disable the composer.')
    } else if (composerProvider !== 'openai') {
      fail(`APP_COMPOSER_PROVIDER="${composerProvider}" is not implemented; use openai or disable the composer.`)
    } else {
      const composerKey = get('APP_COMPOSER_API_KEY')
      if (!composerKey) {
        fail('APP_COMPOSER_PROVIDER=openai requires APP_COMPOSER_API_KEY.')
      } else if (PLACEHOLDER.test(composerKey)) {
        warn('APP_COMPOSER_API_KEY looks like a placeholder; make sure it is a real key.')
      }
      if (!get('APP_COMPOSER_MODEL')) {
        fail('APP_COMPOSER_MODEL is required when the composer is enabled.')
      }
      const composerBaseUrl = get('APP_COMPOSER_BASE_URL')
      if (composerBaseUrl && !composerBaseUrl.startsWith('https://')) {
        fail('APP_COMPOSER_BASE_URL must start with https:// in production.')
      }
      if (composerBaseUrl && /localhost|127\.0\.0\.1|0\.0\.0\.0/i.test(composerBaseUrl)) {
        fail('APP_COMPOSER_BASE_URL points at localhost.')
      }
    }
    const maxCost = Number(get('APP_COMPOSER_MAX_COST_CENTS') || '10')
    if (!Number.isFinite(maxCost) || maxCost <= 0) {
      fail('APP_COMPOSER_MAX_COST_CENTS must be a positive number when the composer is enabled.')
    }
    const costPer1k = Number(get('APP_COMPOSER_COST_PER_1K_TOKENS_MICROS') || '10000')
    if (!Number.isFinite(costPer1k) || costPer1k <= 0) {
      fail('APP_COMPOSER_COST_PER_1K_TOKENS_MICROS must be a positive number when the composer is enabled.')
    }
    const timeout = Number(get('APP_COMPOSER_TIMEOUT_SECONDS') || '30')
    if (!Number.isFinite(timeout) || timeout <= 0) {
      fail('APP_COMPOSER_TIMEOUT_SECONDS must be a positive number when the composer is enabled.')
    }
  } else if (get('APP_COMPOSER_API_KEY')) {
    warn('APP_COMPOSER_API_KEY is set but APP_COMPOSER_ENABLED is false; the composer stays off.')
  }

  if (/^true$/i.test(get('TRAINING_CORPUS_ENABLED'))) {
    const corpusKey = get('TRAINING_CORPUS_KEY')
    if (!corpusKey) {
      fail('TRAINING_CORPUS_KEY is required when TRAINING_CORPUS_ENABLED is true.')
    } else if (Buffer.from(corpusKey, 'base64').length !== 32) {
      fail('TRAINING_CORPUS_KEY must be a base64-encoded 32-byte key.')
    }
    const dir = get('TRAINING_CORPUS_DIR')
    if (!dir || dir.startsWith('./') || dir.startsWith('data/')) {
      warn('TRAINING_CORPUS_DIR looks local; a container host needs a persistent volume.')
    }
  }

  // The backend defaults sourcing to on, so an unset SOURCING_ENABLED means the
  // feed runs. A keyed board with no credential is a failed board at refresh
  // time, which is exactly the kind of deploy-time mistake this file catches.
  const sourcingEnabled = get('SOURCING_ENABLED') === ''
    || /^true$/i.test(get('SOURCING_ENABLED'))
  const sourcingBoards = (get('SOURCING_BOARDS') ?? '')
    .split(',')
    .map((entry) => entry.trim())
    .filter(Boolean)
  const hasBoard = (provider) => sourcingBoards.some((entry) => entry.startsWith(`${provider}:`))

  if (sourcingEnabled && !get('SOURCING_BOARDS')) {
    warn('SOURCING_ENABLED is true but SOURCING_BOARDS is empty; the feed will have nothing to read.')
  }
  if (sourcingEnabled) {
    if (hasBoard('adzuna') && (!get('SOURCING_ADZUNA_APP_ID') || !get('SOURCING_ADZUNA_APP_KEY'))) {
      fail('SOURCING_BOARDS includes an adzuna board but SOURCING_ADZUNA_APP_ID and SOURCING_ADZUNA_APP_KEY are not both set.')
    }
    if (hasBoard('jooble') && !get('SOURCING_JOOBLE_API_KEY')) {
      fail('SOURCING_BOARDS includes a jooble board but SOURCING_JOOBLE_API_KEY is not set.')
    }
    if (hasBoard('careerjet') && !get('SOURCING_CAREERJET_AFFID')) {
      fail('SOURCING_BOARDS includes a careerjet board but SOURCING_CAREERJET_AFFID is not set.')
    }
  }
  if (!hasBoard('adzuna') && (get('SOURCING_ADZUNA_APP_ID') || get('SOURCING_ADZUNA_APP_KEY'))) {
    warn('Adzuna credentials are set but no adzuna board is configured; they are unused.')
  }
  if (!hasBoard('jooble') && get('SOURCING_JOOBLE_API_KEY')) {
    warn('SOURCING_JOOBLE_API_KEY is set but no jooble board is configured; it is unused.')
  }
  if (!hasBoard('careerjet') && get('SOURCING_CAREERJET_AFFID')) {
    warn('SOURCING_CAREERJET_AFFID is set but no careerjet board is configured; it is unused.')
  }

  const apiUrl = get('VITE_API_URL')
  if (apiUrl) {
    if (!apiUrl.startsWith('https://')) fail('VITE_API_URL must start with https:// when set.')
    if (/localhost|127\.0\.0\.1/i.test(apiUrl)) fail('VITE_API_URL points at localhost.')
  }
  const posthogHost = get('VITE_POSTHOG_HOST')
  if (posthogHost && !posthogHost.startsWith('https://')) {
    fail('VITE_POSTHOG_HOST must start with https:// when set.')
  }
  if (!get('VITE_POSTHOG_KEY')) {
    warn('VITE_POSTHOG_KEY is empty; product analytics stays disabled.')
  }
  if (apiUrl || get('VITE_POSTHOG_KEY')) {
    warn('VITE_* values are compiled at build time; pass them with --build-arg, not only --env-file.')
  }

  return { failures, warnings }
}

function main() {
  const file = resolve(process.argv[2] ?? '.env.production')
  let text
  try {
    text = readFileSync(file, 'utf8')
  } catch (error) {
    console.error(`FAIL cannot read ${file}: ${error.message}`)
    process.exit(1)
  }

  const { failures, warnings } = checkEnv(parseEnv(text))

  const legalDir = resolve(dirname(fileURLToPath(import.meta.url)), '..', 'src', 'pages')
  if (!existsSync(legalDir)) {
    warnings.push(`Legal pages not found at ${legalDir}; cannot check for placeholders.`)
  } else {
    for (const placeholder of findLegalPlaceholders(legalDir)) {
      failures.push(`Legal page placeholder ${placeholder} is still present.`)
    }
  }

  for (const warning of warnings) console.warn(`WARN ${warning}`)
  for (const failure of failures) console.error(`FAIL ${failure}`)

  if (failures.length > 0) {
    console.error(`\n${failures.length} production blocker(s) in ${file}.`)
    process.exit(1)
  }
  console.log(`PASS ${file} has no production blockers.`)
}

const isMain = process.argv[1] && pathToFileURL(resolve(process.argv[1])).href === pathToFileURL(fileURLToPath(import.meta.url)).href
if (isMain) main()
