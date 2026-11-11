// Tests for tools/smoke-deploy.mjs.
//
//     node --test tools/smoke-deploy.test.mjs
//
// A local server stands in for a deployment. The cases that matter are the
// ones a real host gets wrong: a readiness probe that ignores the database, a
// protected route that forgot its authentication, and a page missing the
// browser-hardening headers.

import assert from 'node:assert/strict'
import { createServer } from 'node:http'
import { test } from 'node:test'

import { normalizeBaseUrl, runSmoke } from './smoke-deploy.mjs'

function startServer(overrides = {}) {
  const server = createServer((req, res) => {
    const path = new URL(req.url, 'http://localhost').pathname
    const send = (status, body, type = 'application/json', extra = {}) => {
      res.writeHead(status, {
        'content-type': type,
        'x-content-type-options': 'nosniff',
        'x-frame-options': 'DENY',
        ...extra,
      })
      res.end(body)
    }

    if (overrides.before?.(req, res, path, send)) return

    if (path === '/api/health') {
      return send(200, JSON.stringify({ status: 'ok', timestamp: new Date().toISOString() }))
    }
    if (path === '/api/health/ready') {
      return send(200, JSON.stringify({
        status: 'ok',
        timestamp: new Date().toISOString(),
        database: 'up',
      }))
    }
    if (path === '/') {
      return send(200, '<!doctype html><div id="root"></div>', 'text/html; charset=utf-8')
    }
    if (path === '/api/config') {
      return send(200, JSON.stringify({ codeDelivery: 'email' }))
    }
    if (path === '/api/sourcing/status') {
      return send(401, JSON.stringify({ error: 'Unauthorized' }))
    }
    if (path === '/robots.txt') {
      return send(200, 'User-agent: *\n', 'text/plain')
    }
    if (path === '/api/auth/login' && req.method === 'POST') {
      req.resume()
      return send(200, JSON.stringify({ token: 'test-token' }))
    }
    if (path === '/api/tracker') {
      return send(
        req.headers.authorization === 'Bearer test-token' ? 200 : 401,
        JSON.stringify(req.headers.authorization === 'Bearer test-token' ? [] : { error: 'Unauthorized' }),
      )
    }
    return send(404, JSON.stringify({ error: 'Not found' }))
  })

  return new Promise((resolve) => {
    server.listen(0, '127.0.0.1', () => {
      resolve({
        baseUrl: `http://127.0.0.1:${server.address().port}`,
        close: () => new Promise((done) => server.close(done)),
      })
    })
  })
}

test('normalizeBaseUrl removes a trailing slash and rejects non-http URLs', () => {
  assert.equal(normalizeBaseUrl('https://pelagic.example/'), 'https://pelagic.example')
  assert.equal(normalizeBaseUrl('https://pelagic.example/app/'), 'https://pelagic.example/app')
  assert.throws(() => normalizeBaseUrl('ftp://pelagic.example'), /http/)
})

test('a healthy deployment passes every anonymous check', async () => {
  const { baseUrl, close } = await startServer()
  try {
    const results = await runSmoke(baseUrl)
    assert.equal(results.filter((result) => !result.ok).length, 0)
    assert.ok(results.some((result) => result.name === 'GET /api/health/ready reports the database up'))
    assert.ok(results.some((result) => result.skipped && result.name === 'authenticated smoke checks'))
  } finally {
    await close()
  }
})

test('optional credentials enable the authenticated checks', async () => {
  const { baseUrl, close } = await startServer()
  try {
    const results = await runSmoke(baseUrl, { email: 'smoke@example.com', password: 'not-a-real-password' })
    assert.equal(results.filter((result) => !result.ok).length, 0)
    assert.ok(results.some((result) => result.name === 'an authenticated tracker request returns 200' && result.ok))
    assert.equal(results.some((result) => result.skipped), false)
  } finally {
    await close()
  }
})

test('a readiness probe that ignores the database is a failure', async () => {
  const { baseUrl, close } = await startServer({
    before: (req, res, path, send) => {
      if (path !== '/api/health/ready') return false
      send(503, JSON.stringify({ status: 'degraded', timestamp: new Date().toISOString(), database: 'down' }))
      return true
    },
  })
  try {
    const results = await runSmoke(baseUrl)
    const readiness = results.find((result) => result.name === 'GET /api/health/ready returns 200')
    assert.equal(readiness.ok, false)
    const database = results.find((result) => result.name === 'GET /api/health/ready reports the database up')
    assert.equal(database.ok, false)
  } finally {
    await close()
  }
})

test('a protected route that answers anonymously is a failure', async () => {
  const { baseUrl, close } = await startServer({
    before: (req, res, path, send) => {
      if (path !== '/api/sourcing/status') return false
      send(200, JSON.stringify({ jobs: [] }))
      return true
    },
  })
  try {
    const results = await runSmoke(baseUrl)
    const protectedRoute = results.find((result) => result.name === 'anonymous sourcing status is rejected')
    assert.equal(protectedRoute.ok, false)
  } finally {
    await close()
  }
})

test('a page without the hardening headers is a failure', async () => {
  const { baseUrl, close } = await startServer({
    before: (req, res, path) => {
      if (path !== '/') return false
      res.writeHead(200, { 'content-type': 'text/html; charset=utf-8' })
      res.end('<!doctype html><div id="root"></div>')
      return true
    },
  })
  try {
    const results = await runSmoke(baseUrl)
    const contentType = results.find((result) => result.name === 'X-Content-Type-Options is nosniff')
    assert.equal(contentType.ok, false)
    const framing = results.find((result) => result.name === 'a frame or content-security policy is present')
    assert.equal(framing.ok, false)
  } finally {
    await close()
  }
})
