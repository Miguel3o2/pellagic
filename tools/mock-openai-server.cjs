#!/usr/bin/env node
/*
 * A throwaway OpenAI-compatible server for exercising the AI editor end to end
 * without a key and without spending anything.
 *
 *   node tools/mock-openai-server.cjs               # listens on 127.0.0.1:8787
 *   PORT=9999 MOCK_MODEL=llama3.2 node tools/mock-openai-server.cjs
 *
 * Then start the backend pointed at it:
 *
 *   OPENAI_BASE_URL=http://localhost:8787/v1 OPENAI_API_KEY=test OPENAI_MODEL=mock-model
 *
 * It answers POST /v1/chat/completions with a canned "edit" derived from the
 * prompt, and GET /v1/models with a model list. GET /__last returns the last
 * request it received, which is how the integration is checked.
 *
 * This is a plumbing test, not a model: it reads nothing and improves nothing.
 */

const http = require('http')

const PORT = Number(process.env.PORT || 8787)
const MODEL = process.env.MODEL || process.env.MOCK_MODEL || 'mock-model'

let lastRequest = null

function readBody(req) {
  return new Promise((resolve) => {
    let body = ''
    req.on('data', (chunk) => {
      body += chunk
    })
    req.on('end', () => resolve(body))
  })
}

function sendJson(res, status, payload) {
  const body = JSON.stringify(payload)
  res.writeHead(status, {
    'Content-Type': 'application/json',
    'Content-Length': Buffer.byteLength(body),
  })
  res.end(body)
}

/** Pull one labelled section out of the prompt the editor sends. */
function section(prompt, start, end) {
  const from = prompt.indexOf(start)
  if (from === -1) return ''
  const rest = prompt.slice(from + start.length)
  const to = end ? rest.indexOf(end) : -1
  return (to === -1 ? rest : rest.slice(0, to)).trim()
}

const server = http.createServer(async (req, res) => {
  const url = (req.url || '/').split('?')[0]
  const body = await readBody(req)

  if (url === '/__last' && req.method === 'GET') {
    return sendJson(res, 200, lastRequest || { note: 'no request received yet' })
  }

  if (url === '/v1/models' && req.method === 'GET') {
    return sendJson(res, 200, { object: 'list', data: [{ id: MODEL, object: 'model' }] })
  }

  if (url === '/v1/chat/completions' && req.method === 'POST') {
    let parsed
    try {
      parsed = JSON.parse(body || '{}')
    } catch {
      return sendJson(res, 400, { error: { message: 'Body was not JSON', type: 'invalid_request_error' } })
    }

    const messages = Array.isArray(parsed.messages) ? parsed.messages : []
    const userPrompt = messages.map((m) => m.content || '').join('\n')
    const system = messages.find((m) => m.role === 'system')

    lastRequest = {
      method: req.method,
      url,
      model: parsed.model || null,
      authorization: req.headers.authorization || null,
      contentType: req.headers['content-type'] || null,
      messageCount: messages.length,
      systemPrompt: system ? system.content : null,
      userPrompt,
    }

    const resume =
      section(userPrompt, 'ORIGINAL RESUME:', 'INSTRUCTIONS:') || section(userPrompt, 'RESUME:', 'Provide')
    const missing = section(userPrompt, 'MISSING SKILLS:', 'JOB DESCRIPTION:')
    const additions = missing
      ? missing
          .split(',')
          .map((skill) => '[' + skill.trim() + ']')
          .join(' ')
      : ''

    const content = additions ? resume + '\n\nPROPOSED ADDITIONS (mock): ' + additions : resume

    return sendJson(res, 200, {
      id: 'chatcmpl-mock',
      object: 'chat.completion',
      created: Math.floor(Date.now() / 1000),
      model: parsed.model || MODEL,
      choices: [{ index: 0, message: { role: 'assistant', content }, finish_reason: 'stop' }],
      usage: {
        prompt_tokens: userPrompt.length,
        completion_tokens: content.length,
        total_tokens: userPrompt.length + content.length,
      },
    })
  }

  sendJson(res, 404, { error: { message: 'Not found: ' + url, type: 'invalid_request_error' } })
})

server.listen(PORT, '127.0.0.1', () => {
  console.log('mock OpenAI-compatible server on http://127.0.0.1:' + PORT + '/v1 (model: ' + MODEL + ')')
})
