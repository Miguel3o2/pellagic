import { expect, test, type Page } from '@playwright/test'

const JOB_URL = 'https://www.linkedin.com/jobs/view/123'
const FALLBACK_JOB_URL = 'https://www.linkedin.com/jobs/view/456'

const FIXTURE = `<!doctype html>
<html lang="en">
  <head>
    <meta charset="utf-8" />
    <title>Senior Product Designer at Northstar</title>
    <script type="application/ld+json">
      {
        "@context": "https://schema.org",
        "@type": "JobPosting",
        "title": "Senior Product Designer",
        "hiringOrganization": { "@type": "Organization", "name": "Northstar" },
        "jobLocation": {
          "@type": "Place",
          "address": {
            "@type": "PostalAddress",
            "addressLocality": "London",
            "addressCountry": "GB"
          }
        },
        "description": "<p>Build &amp; ship the design system.</p>",
        "datePosted": "2026-11-08",
        "url": "${JOB_URL}"
      }
    </script>
  </head>
  <body>
    <main>
      <div data-job-id="123">
        <a href="${JOB_URL}">Senior Product Designer</a>
        <button type="button">Easy Apply</button>
      </div>
      <h1>Senior Product Designer</h1>
      <p>Northstar</p>
      <p>London</p>
    </main>
  </body>
</html>`

const LINKEDIN_FALLBACK_FIXTURE = `<!doctype html>
<html lang="en">
  <head><meta charset="utf-8" /><title>LinkedIn</title></head>
  <body>
    <main>
      <h1 class="job-details-jobs-unified-top-card__job-title">Staff Product Designer</h1>
      <div class="job-details-jobs-unified-top-card__company-name">Northstar</div>
      <div class="job-details-jobs-unified-top-card__bullet">London, England, United Kingdom</div>
      <div class="jobs-description__content">Build &amp; ship the design system.</div>
      <button type="button">Easy Apply</button>
    </main>
  </body>
</html>`

type PanelMessage = {
  type: string
  job?: Record<string, unknown>
}

async function installPanel(page: Page) {
  await page.evaluate(() => {
    const messages: PanelMessage[] = []
    ;(window as unknown as { __pelagicMessages: PanelMessage[] }).__pelagicMessages = messages
    const runtime = {
      lastError: null,
      sendMessage: (message: PanelMessage, callback: (response: unknown) => void) => {
        messages.push(message)
        if (message.type === 'pelagic:panelState') {
          callback({ ok: true, value: { connected: true, siteUrl: 'http://localhost:5173' } })
          return
        }
        if (message.type === 'pelagic:saveCapturedJob') {
          callback({ ok: true, value: { created: 1, updated: 0, job: message.job } })
          return
        }
        callback({ ok: true, value: true })
      },
      onMessage: { addListener: () => {} },
    }
    Object.defineProperty(window, 'chrome', {
      configurable: true,
      value: { runtime },
    })
  })

  await page.addScriptTag({ path: 'extension/capture.js' })
  await page.addScriptTag({ path: 'extension/panel-core.js' })
  await page.addScriptTag({ path: 'extension/job-panel.js' })
}

async function serveFixture(page: Page, url: string, body = FIXTURE) {
  await page.route(url, (route) => route.fulfill({
    status: 200,
    contentType: 'text/html',
    body,
  }))
  await page.goto(url)
  await installPanel(page)
}

test.describe('browser job panel', () => {
  test('opens from the launcher on a posting and saves the role', async ({ page }) => {
    await serveFixture(page, JOB_URL)

    const launcher = page.locator('[data-pelagic="launcher"]')
    await expect(launcher).toBeVisible()
    await launcher.click()

    await expect(page.locator('[data-pelagic="title"]')).toHaveText('Senior Product Designer')
    await expect(page.locator('[data-pelagic="company"]')).toHaveText('Northstar')

    const save = page.locator('[data-pelagic="save"]')
    await expect(save).toBeEnabled()
    await save.click()
    await expect(page.locator('[data-pelagic="status"]')).toContainText('Saved to your tracker')

    const messages = await page.evaluate(
      () => (window as unknown as { __pelagicMessages: PanelMessage[] }).__pelagicMessages
    )
    const sent = messages.find((message) => message.type === 'pelagic:saveCapturedJob')
    expect(sent?.job).toMatchObject({
      jobTitle: 'Senior Product Designer',
      company: 'Northstar',
      location: 'London, GB',
      jobUrl: JOB_URL,
      source: 'LINKEDIN',
      easyApply: true,
      postedAt: '2026-11-08',
    })
  })

  test('opens after a click on a job card on a search page', async ({ page }) => {
    await serveFixture(page, 'https://www.linkedin.com/jobs/search/?keywords=design')

    await expect(page.locator('[data-pelagic="launcher"]')).toHaveCount(0)
    await page.locator('[data-job-id="123"]').click()

    await expect(page.locator('[data-pelagic="title"]')).toHaveText('Senior Product Designer')
    await expect(page.locator('[data-pelagic="save"]')).toBeEnabled()
  })

  test('falls back to the board selectors when the page has no JSON-LD', async ({ page }) => {
    await serveFixture(page, FALLBACK_JOB_URL, LINKEDIN_FALLBACK_FIXTURE)

    await page.locator('[data-pelagic="launcher"]').click()

    await expect(page.locator('[data-pelagic="title"]')).toHaveText('Staff Product Designer')
    await expect(page.locator('[data-pelagic="company"]')).toHaveText('Northstar')
    await expect(page.locator('[data-pelagic="save"]')).toBeEnabled()
  })
})
