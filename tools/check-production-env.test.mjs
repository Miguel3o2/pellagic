// Tests for tools/check-production-env.mjs.
//
//     node --test tools/check-production-env.test.mjs
//
// The cases that matter are the ones the backend guard cannot see: a
// half-configured Stripe set, a localhost origin, a build-time analytics key,
// and the frontend/API split.

import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { mkdtempSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { test } from 'node:test'

import { checkEnv, findLegalPlaceholders, parseEnv } from './check-production-env.mjs'

// Generated, not a literal: the secret scanner correctly treats a hard-coded
// JWT key in the tree as a finding.
const JWT_SECRET = randomBytes(32).toString('hex')

function valid(overrides = {}) {
  return parseEnv(`
    SPRING_PROFILES_ACTIVE=prod
    JWT_SECRET=${JWT_SECRET}
    SPRING_DATASOURCE_URL=jdbc:postgresql://db.internal:5432/pelagic?sslmode=require
    SPRING_DATASOURCE_USERNAME=pelagic
    SPRING_DATASOURCE_PASSWORD=not-a-real-password
    APP_FRONTEND_URL=https://pelagic.app
    APP_ALLOWED_ORIGINS=https://pelagic.app
    MAIL_PROVIDER=sendgrid
    SENDGRID_API_KEY=SG.realistic-key-value
    MAIL_FROM=no-reply@pelagic.app
    SIGNUP_ALLOWED_DOMAINS=pelagic.app
    TERMS_VERSION=2026-11-05
    STRIPE_SECRET_KEY=sk_live_realistic
    STRIPE_WEBHOOK_SECRET=whsec_realistic
    STRIPE_STARTER_MONTHLY_PRICE_ID=price_starter_monthly
    STRIPE_STARTER_ANNUAL_PRICE_ID=price_starter_annual
    STRIPE_PRO_MONTHLY_PRICE_ID=price_pro_monthly
    STRIPE_PRO_ANNUAL_PRICE_ID=price_pro_annual
    OPENAI_API_KEY=sk-realistic-model-key
    VITE_POSTHOG_KEY=phc_realistic
    ${Object.entries(overrides).map(([key, value]) => `${key}=${value}`).join('\n')}
  `)
}

test('a complete production environment has no blockers', () => {
  const { failures } = checkEnv(valid())
  assert.deepEqual(failures, [])
})

test('parseEnv ignores comments and blanks and strips quotes', () => {
  const values = parseEnv(`
    # comment
    export A="quoted value"
    B='single'
    C=plain
    not a pair
  `)
  assert.equal(values.get('A'), 'quoted value')
  assert.equal(values.get('B'), 'single')
  assert.equal(values.get('C'), 'plain')
})

test('legal placeholders in the shipped pages are reported', () => {
  const dir = mkdtempSync(join(tmpdir(), 'pelagic-legal-'))
  try {
    writeFileSync(join(dir, 'Terms.tsx'), '<strong>[Company legal name]</strong>')
    writeFileSync(join(dir, 'Privacy.tsx'), 'write to [privacy contact email]')
    assert.deepEqual(
      findLegalPlaceholders(dir).sort(),
      ['[Company legal name]', '[privacy contact email]'].sort(),
    )
  } finally {
    rmSync(dir, { recursive: true, force: true })
  }
})

test('a filled-in legal page has no placeholders', () => {
  const dir = mkdtempSync(join(tmpdir(), 'pelagic-legal-'))
  try {
    writeFileSync(join(dir, 'Terms.tsx'), '<strong>Pelagic Ltd</strong>')
    writeFileSync(join(dir, 'Privacy.tsx'), 'write to privacy@pelagic.test')
    assert.deepEqual(findLegalPlaceholders(dir), [])
  } finally {
    rmSync(dir, { recursive: true, force: true })
  }
})

test('the embedded H2 database is refused', () => {
  const { failures } = checkEnv(valid({ SPRING_DATASOURCE_URL: 'jdbc:h2:file:./data/pelagic' }))
  assert.ok(failures.some((failure) => failure.includes('PostgreSQL')))
})

test('the repository JWT placeholder is refused', () => {
  const { failures } = checkEnv(valid({ JWT_SECRET: 'dev-only-insecure-secret-change-me-1234567890' }))
  assert.ok(failures.some((failure) => failure.includes('placeholder')))
})

test('a short JWT secret is refused', () => {
  const { failures } = checkEnv(valid({ JWT_SECRET: 'too-short' }))
  assert.ok(failures.some((failure) => failure.includes('32 bytes')))
})

test('console-only mail is refused', () => {
  const values = valid()
  values.set('MAIL_PROVIDER', 'console')
  values.delete('SENDGRID_API_KEY')
  const { failures } = checkEnv(values)
  assert.ok(failures.some((failure) => failure.includes('MAIL_PROVIDER')))
})

test('an explicitly selected SMTP path is accepted', () => {
  const values = valid()
  values.set('MAIL_PROVIDER', 'smtp')
  values.delete('SENDGRID_API_KEY')
  values.set('SPRING_MAIL_HOST', 'smtp.mailprovider.test')
  values.set('SPRING_MAIL_PORT', '587')
  values.set('SPRING_MAIL_USERNAME', 'mailer')
  values.set('SPRING_MAIL_PASSWORD', 'not-a-real-password')
  const { failures } = checkEnv(values)
  assert.deepEqual(failures, [])
})

test('a half-configured Stripe set is refused', () => {
  const values = valid()
  values.delete('STRIPE_PRO_ANNUAL_PRICE_ID')
  const { failures } = checkEnv(values)
  assert.ok(failures.some((failure) => failure.includes('STRIPE_PRO_ANNUAL_PRICE_ID')))
})

test('localhost origins are refused', () => {
  const { failures } = checkEnv(valid({ APP_FRONTEND_URL: 'http://localhost:8080' }))
  assert.ok(failures.some((failure) => failure.includes('localhost')))
})

test('the unsafe production escape hatch is refused', () => {
  const { failures } = checkEnv(valid({ APP_ALLOW_UNSAFE_PRODUCTION: 'true' }))
  assert.ok(failures.some((failure) => failure.includes('APP_ALLOW_UNSAFE_PRODUCTION')))
})

test('the corpus cannot be enabled without a key', () => {
  const { failures } = checkEnv(valid({ TRAINING_CORPUS_ENABLED: 'true' }))
  assert.ok(failures.some((failure) => failure.includes('TRAINING_CORPUS_KEY')))
})

test('missing analytics is a warning, not a blocker', () => {
  const values = valid()
  values.delete('VITE_POSTHOG_KEY')
  const { failures, warnings } = checkEnv(values)
  assert.deepEqual(failures, [])
  assert.ok(warnings.some((warning) => warning.includes('VITE_POSTHOG_KEY')))
})

test('the frontend origin must be in the allow-list', () => {
  const { failures } = checkEnv(valid({ APP_ALLOWED_ORIGINS: 'https://other.example' }))
  assert.ok(failures.some((failure) => failure.includes('must include APP_FRONTEND_URL')))
})

test('origin comparison ignores a trailing slash', () => {
  const { failures } = checkEnv(valid({
    APP_FRONTEND_URL: 'https://pelagic.app/',
    APP_ALLOWED_ORIGINS: 'https://pelagic.app/',
  }))
  assert.deepEqual(failures, [])
})

test('the local mail default is refused', () => {
  const { failures } = checkEnv(valid({ MAIL_FROM: 'no-reply@pelagic.local' }))
  assert.ok(failures.some((failure) => failure.includes('local default')))
})

test('a malformed sender address is refused', () => {
  const { failures } = checkEnv(valid({ MAIL_FROM: 'not-an-address' }))
  assert.ok(failures.some((failure) => failure.includes('valid email address')))
})

test('an invalid corpus key is refused when the corpus is on', () => {
  const { failures } = checkEnv(valid({
    TRAINING_CORPUS_ENABLED: 'true',
    TRAINING_CORPUS_KEY: 'not-a-32-byte-key',
  }))
  assert.ok(failures.some((failure) => failure.includes('base64-encoded 32-byte key')))
})

test('a 32-byte corpus key is accepted', () => {
  const key = randomBytes(32).toString('base64')
  const { failures } = checkEnv(valid({
    TRAINING_CORPUS_ENABLED: 'true',
    TRAINING_CORPUS_KEY: key,
  }))
  assert.deepEqual(failures, [])
})

test('a Stripe test key is a warning, not a blocker', () => {
  const { failures, warnings } = checkEnv(valid({ STRIPE_SECRET_KEY: 'sk_test_realistic' }))
  assert.deepEqual(failures, [])
  assert.ok(warnings.some((warning) => warning.includes('test key')))
})

test('a remote database without sslmode is a warning', () => {
  const { failures, warnings } = checkEnv(valid({
    SPRING_DATASOURCE_URL: 'jdbc:postgresql://db.example.com:5432/pelagic',
  }))
  assert.deepEqual(failures, [])
  assert.ok(warnings.some((warning) => warning.includes('sslmode')))
})

test('an enabled composer without a provider is refused', () => {
  const { failures } = checkEnv(valid({ APP_COMPOSER_ENABLED: 'true' }))
  assert.ok(failures.some((failure) => failure.includes('APP_COMPOSER_PROVIDER')))
})

test('an enabled composer with openai and a key is accepted', () => {
  const { failures } = checkEnv(valid({
    APP_COMPOSER_ENABLED: 'true',
    APP_COMPOSER_PROVIDER: 'openai',
    APP_COMPOSER_API_KEY: 'sk-composer-realistic',
    APP_COMPOSER_MODEL: 'gpt-4o-mini',
    APP_COMPOSER_BASE_URL: 'https://api.openai.com/v1',
    APP_COMPOSER_MAX_COST_CENTS: '10',
    APP_COMPOSER_COST_PER_1K_TOKENS_MICROS: '10000',
    APP_COMPOSER_TIMEOUT_SECONDS: '30',
  }))
  assert.deepEqual(failures, [])
})

test('an enabled composer with a non-positive cost rate is refused', () => {
  const { failures } = checkEnv(valid({
    APP_COMPOSER_ENABLED: 'true',
    APP_COMPOSER_PROVIDER: 'openai',
    APP_COMPOSER_API_KEY: 'sk-composer-realistic',
    APP_COMPOSER_MODEL: 'gpt-4o-mini',
    APP_COMPOSER_BASE_URL: 'https://api.openai.com/v1',
    APP_COMPOSER_COST_PER_1K_TOKENS_MICROS: '0',
  }))
  assert.ok(failures.some((failure) => failure.includes('APP_COMPOSER_COST_PER_1K_TOKENS_MICROS')))
})

test('an enabled composer with a localhost base URL is refused', () => {
  const { failures } = checkEnv(valid({
    APP_COMPOSER_ENABLED: 'true',
    APP_COMPOSER_PROVIDER: 'openai',
    APP_COMPOSER_API_KEY: 'sk-composer-realistic',
    APP_COMPOSER_MODEL: 'gpt-4o-mini',
    APP_COMPOSER_BASE_URL: 'http://localhost:11434/v1',
  }))
  assert.ok(failures.some((failure) => failure.includes('APP_COMPOSER_BASE_URL')))
})

test('a composer key with the composer off is a warning, not a blocker', () => {
  const { failures, warnings } = checkEnv(valid({ APP_COMPOSER_API_KEY: 'sk-composer-realistic' }))
  assert.deepEqual(failures, [])
  assert.ok(warnings.some((warning) => warning.includes('APP_COMPOSER_API_KEY')))
})

test('a keyed Adzuna board without credentials is refused', () => {
  const { failures } = checkEnv(valid({
    SOURCING_BOARDS: 'adzuna:gb:software-engineer:london',
  }))
  assert.ok(failures.some((failure) => failure.includes('SOURCING_ADZUNA_APP_ID')))
})

test('a keyed Adzuna board with credentials is accepted', () => {
  const { failures } = checkEnv(valid({
    SOURCING_BOARDS: 'adzuna:gb:software-engineer:london',
    SOURCING_ADZUNA_APP_ID: 'adzuna-app-id',
    SOURCING_ADZUNA_APP_KEY: 'adzuna-app-key',
  }))
  assert.deepEqual(failures, [])
})

test('a keyed Jooble board without a key is refused', () => {
  const { failures } = checkEnv(valid({
    SOURCING_BOARDS: 'jooble:software-engineer:london',
  }))
  assert.ok(failures.some((failure) => failure.includes('SOURCING_JOOBLE_API_KEY')))
})

test('a keyed Careerjet board without an affid is refused', () => {
  const { failures } = checkEnv(valid({
    SOURCING_BOARDS: 'careerjet:en_GB:software-engineer:london',
  }))
  assert.ok(failures.some((failure) => failure.includes('SOURCING_CAREERJET_AFFID')))
})

test('keyed-board credentials without a board are a warning', () => {
  const { failures, warnings } = checkEnv(valid({
    SOURCING_BOARDS: 'remoteok:all',
    SOURCING_JOOBLE_API_KEY: 'jooble-key',
  }))
  assert.deepEqual(failures, [])
  assert.ok(warnings.some((warning) => warning.includes('SOURCING_JOOBLE_API_KEY')))
})

test('keyed-board credentials are not required when sourcing is disabled', () => {
  const { failures } = checkEnv(valid({
    SOURCING_ENABLED: 'false',
    SOURCING_BOARDS: 'adzuna:gb:software-engineer:london',
  }))
  assert.deepEqual(failures, [])
})
