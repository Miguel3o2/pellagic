#!/usr/bin/env node
/**
 * A throwaway SMTP server, so email delivery can be exercised without a real
 * mailbox or credentials.
 *
 * It speaks only what JavaMail needs: EHLO, AUTH (PLAIN and LOGIN), MAIL FROM,
 * RCPT TO, DATA, QUIT. Each accepted message is written to SMTP_MAILBOX_FILE
 * (default smtp-mailbox.txt) and announced on stdout.
 *
 * Deliberately does NOT advertise STARTTLS: advertising it would make the client
 * attempt a TLS handshake this server cannot answer.
 *
 *   node tools/mock-smtp-server.cjs
 *   # then start the backend with
 *   #   SPRING_MAIL_HOST=127.0.0.1 SPRING_MAIL_PORT=2525
 *   #   SPRING_MAIL_USERNAME=you@example.com SPRING_MAIL_PASSWORD=anything
 *
 * It is a plumbing test, not a mail server: it reads nothing and delivers nowhere.
 */

const net = require('node:net')
const fs = require('node:fs')

const PORT = Number(process.env.SMTP_PORT || 2525)
const OUT = process.env.SMTP_MAILBOX_FILE || 'smtp-mailbox.txt'

let received = 0

const server = net.createServer((socket) => {
  socket.setEncoding('utf8')

  let buffer = ''
  let state = 'command'
  let message = []
  let from = ''
  let recipients = []

  const reply = (line) => socket.write(line + '\r\n')

  reply('220 mock-smtp ready')

  socket.on('data', (chunk) => {
    buffer += chunk

    let newline
    while ((newline = buffer.indexOf('\r\n')) >= 0) {
      const line = buffer.slice(0, newline)
      buffer = buffer.slice(newline + 2)

      if (state === 'data') {
        if (line === '.') {
          state = 'command'
          received += 1
          fs.appendFileSync(
            OUT,
            `message ${received}\n` +
              `from: ${from}\n` +
              `rcpt: ${recipients.join(', ')}\n\n` +
              `${message.join('\n')}\n\n`
          )
          console.log(`[mock-smtp] message ${received} from <${from}> for <${recipients.join(', ')}>`)
          message = []
          from = ''
          recipients = []
          reply('250 Message accepted')
        } else {
          // Undo the dot-stuffing the sender applied.
          message.push(line.startsWith('..') ? line.slice(1) : line)
        }
        continue
      }

      if (state === 'auth-user') {
        state = 'auth-pass'
        reply('334 UGFzc3dvcmQ6')
        continue
      }

      if (state === 'auth-pass' || state === 'auth-plain') {
        state = 'command'
        reply('235 Authentication successful')
        continue
      }

      const upper = line.toUpperCase()
      const address = () => (line.match(/<([^>]*)>/) || [, ''])[1]

      if (upper.startsWith('EHLO') || upper.startsWith('HELO')) {
        reply('250-mock-smtp')
        reply('250 AUTH PLAIN LOGIN')
      } else if (upper.startsWith('AUTH LOGIN')) {
        state = 'auth-user'
        reply('334 VXNlcm5hbWU6')
      } else if (upper === 'AUTH PLAIN') {
        state = 'auth-plain'
        reply('334 ')
      } else if (upper.startsWith('AUTH PLAIN')) {
        reply('235 Authentication successful')
      } else if (upper.startsWith('MAIL FROM')) {
        from = address()
        reply('250 OK')
      } else if (upper.startsWith('RCPT TO')) {
        recipients.push(address())
        reply('250 OK')
      } else if (upper === 'DATA') {
        state = 'data'
        reply('354 Send the message, ending with a line containing only a period')
      } else if (upper === 'RSET') {
        message = []
        from = ''
        recipients = []
        reply('250 OK')
      } else if (upper === 'QUIT') {
        reply('221 Bye')
        socket.end()
      } else {
        reply('250 OK')
      }
    }
  })

  socket.on('error', () => {})
})

server.listen(PORT, '127.0.0.1', () => {
  console.log(`[mock-smtp] listening on 127.0.0.1:${PORT}, writing to ${OUT}`)
})
