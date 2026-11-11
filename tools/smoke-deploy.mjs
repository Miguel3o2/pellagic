// Deployment smoke test.
//
//     node tools/smoke-deploy.mjs https://your-domain.example
//     $env:SMOKE_EMAIL='...'; $env:SMOKE_PASSWORD='...'; npm run smoke:deploy -- https://...
//
// This is deliberately read-only. It never creates an account, changes a plan,
// sends mail, or writes a tracker row. The optional login checks use an account
// you already control; without those variables they are reported as skipped.
//
// Run it against the deployed same-origin service, not the Vite dev server. The
// security-header checks are part of the deployment contract; Vite does not set
// the backend's page-chain headers.

import { resolve } from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'

const DEFAULT_TIMEOUT_MS = 10_000

/** Keep a base URL's path but remove the trailing slash that would double up. */
export function normalizeBaseUrl(value) {
  const url = new URL(String(value))
  if (url.protocol !== 'http:' && url.protocol !== 'https:') {
    throw new Error('The smoke-test base URL must start with http:// or https://.')
  }
  return `${url.origin}${url.pathname.replace(/\/+$/, '')}`
}

async function readJson(response) {
  const text = await response.text()
  try {
    return JSON.parse(text)
  } catch {
    return null
  }
}

async function request(baseUrl, path, options = {}) {
  const response = await fetch(`${baseUrl}${path}`, {
    method: options.method ?? 'GET',
    redirect: 'manual',
    headers: {
      accept: 'application/json, text/html;q=0.9, */*;q=0.1',
      'user-agent': 'Pelagic deployment smoke test',
      ...(options.headers ?? {}),
    },
    body: options.body,
    signal: AbortSignal.timeout(options.timeoutMs ?? DEFAULT_TIMEOUT_MS),
  })
  return response
}

/**
 * Run the checks and return a flat list. Each entry has `name`, `ok`, and a
 * short `detail`; skipped optional checks have `skipped: true` and `ok: true`.
 * The function does not exit the process, which makes it testable.
 */
export async function runSmoke(baseUrl, options = {}) {
  const results = []
  const check = (name, ok, detail = '') => {
    results.push({ name, ok: Boolean(ok), detail })
  }
  const attempt = async (name, fn) => {
    try {
      return await fn()
    } catch (error) {
      check(name, false, `request failed: ${error.message}`)
      return null
    }
  }

  const health = await attempt('GET /api/health', () => request(baseUrl, '/api/health'))
  if (health) {
    const body = await readJson(health)
    check('GET /api/health returns 200', health.status === 200, `HTTP ${health.status}`)
    check('GET /api/health reports ok', body?.status === 'ok', body?.status ?? 'no JSON body')
    check(
      'GET /api/health has a parseable timestamp',
      typeof body?.timestamp === 'string' && !Number.isNaN(Date.parse(body.timestamp)),
      body?.timestamp ?? 'no timestamp',
    )
  }

  const ready = await attempt('GET /api/health/ready', () => request(baseUrl, '/api/health/ready'))
  if (ready) {
    const body = await readJson(ready)
    check('GET /api/health/ready returns 200', ready.status === 200, `HTTP ${ready.status}`)
    check(
      'GET /api/health/ready reports the database up',
      body?.status === 'ok' && body?.database === 'up',
      body ? `${body.status ?? 'unknown'}/${body.database ?? 'unknown'}` : 'no JSON body',
    )
  }

  const home = await attempt('GET /', () => request(baseUrl, '/'))
  if (home) {
    const text = await home.text()
    const contentType = home.headers.get('content-type') ?? ''
    check('GET / returns 200', home.status === 200, `HTTP ${home.status}`)
    check('GET / is HTML', contentType.includes('text/html'), contentType || 'no content type')
    check(
      'GET / contains the application root',
      text.includes('id="root"') || text.includes('Pelagic'),
      text.includes('id="root"') ? 'found id="root"' : 'marker not found',
    )
    check(
      'X-Content-Type-Options is nosniff',
      home.headers.get('x-content-type-options') === 'nosniff',
      home.headers.get('x-content-type-options') ?? 'missing',
    )
    check(
      'a frame or content-security policy is present',
      Boolean(home.headers.get('x-frame-options') || home.headers.get('content-security-policy')),
      home.headers.get('x-frame-options') ?? home.headers.get('content-security-policy') ?? 'missing',
    )
  }

  const config = await attempt('GET /api/config', () => request(baseUrl, '/api/config'))
  if (config) {
    const body = await readJson(config)
    check('GET /api/config returns 200', config.status === 200, `HTTP ${config.status}`)
    check(
      'GET /api/config does not use console verification codes',
      body?.codeDelivery !== 'console',
      body?.codeDelivery ?? 'no delivery mode',
    )
  }

  const protectedRoute = await attempt('GET /api/sourcing/status', () =>
    request(baseUrl, '/api/sourcing/status'),
  )
  if (protectedRoute) {
    check(
      'anonymous sourcing status is rejected',
      protectedRoute.status === 401,
      `HTTP ${protectedRoute.status}`,
    )
  }

  const robots = await attempt('GET /robots.txt', () => request(baseUrl, '/robots.txt'))
  if (robots) {
    check('GET /robots.txt returns 200', robots.status === 200, `HTTP ${robots.status}`)
  }

  if (options.email && options.password) {
    const login = await attempt('POST /api/auth/login', () =>
      request(baseUrl, '/api/auth/login', {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({ email: options.email, password: options.password }),
      }),
    )
    if (login) {
      const body = await readJson(login)
      check('POST /api/auth/login returns 200', login.status === 200, `HTTP ${login.status}`)
      check(
        'login returns a session token',
        typeof body?.token === 'string' && body.token.length > 0,
        body?.token ? 'token present' : 'no token',
      )
      if (body?.token) {
        const tracker = await attempt('GET /api/tracker', () =>
          request(baseUrl, '/api/tracker', {
            headers: { authorization: `Bearer ${body.token}` },
          }),
        )
        if (tracker) {
          check(
            'an authenticated tracker request returns 200',
            tracker.status === 200,
            `HTTP ${tracker.status}`,
          )
        }
      }
    }
  } else {
    results.push({
      name: 'authenticated smoke checks',
      ok: true,
      skipped: true,
      detail: 'set SMOKE_EMAIL and SMOKE_PASSWORD to enable',
    })
  }

  return results
}

function printResults(results) {
  for (const result of results) {
    if (result.skipped) {
      console.log(`SKIP ${result.name} (${result.detail})`)
    } else {
      console.log(`${result.ok ? 'PASS' : 'FAIL'} ${result.name}${result.detail ? ` — ${result.detail}` : ''}`)
    }
  }
}

async function main() {
  const rawBaseUrl = process.argv[2]
  if (!rawBaseUrl) {
    console.error('Usage: node tools/smoke-deploy.mjs https://your-domain.example')
    console.error('Optional: set SMOKE_EMAIL and SMOKE_PASSWORD for the authenticated checks.')
    process.exit(2)
  }

  let baseUrl
  try {
    baseUrl = normalizeBaseUrl(rawBaseUrl)
  } catch (error) {
    console.error(`FAIL ${error.message}`)
    process.exit(2)
  }

  let results
  try {
    results = await runSmoke(baseUrl, {
      email: process.env.SMOKE_EMAIL,
      password: process.env.SMOKE_PASSWORD,
    })
  } catch (error) {
    console.error(`FAIL could not reach ${baseUrl}: ${error.message}`)
    process.exit(1)
  }

  printResults(results)
  const failures = results.filter((result) => !result.ok)
  if (failures.length > 0) {
    console.error(`\n${failures.length} smoke check(s) failed against ${baseUrl}.`)
    process.exit(1)
  }
  console.log(`\nPASS ${baseUrl} passed the deployment smoke test.`)
}

const isMain =
  process.argv[1] &&
  pathToFileURL(resolve(process.argv[1])).href ===
    pathToFileURL(fileURLToPath(import.meta.url)).href
if (isMain) {
  main()
}
