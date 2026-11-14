import { expect, test, type Page, type Route } from '@playwright/test'

const job = {
  id: 1,
  provider: 'jooble',
  board: 'software-engineer:United-Kingdom',
  company: 'Northwind',
  title: 'Staff Backend Engineer',
  location: 'London',
  jobUrl: 'https://example.com/jobs/1',
  department: 'Engineering',
  employmentType: 'Full-time',
  remote: false,
  workMode: 'ONSITE',
  salaryText: '£70,000 - £90,000',
  salaryMin: 70000,
  salaryMax: 90000,
  salaryCurrency: 'GBP',
  salaryPeriod: 'YEAR',
  salaryAnnualMin: 70000,
  salaryAnnualMax: 90000,
  postedAt: '2026-11-10T00:00:00',
  firstSeenAt: '2026-11-10T00:00:00',
  lastSeenAt: '2026-11-14T00:00:00',
  saved: false,
  trackedJobId: null,
  matchStatus: null,
  matchScore: null,
}

const status = {
  enabled: true,
  schedulerEnabled: true,
  refreshing: false,
  boards: ['jooble:software-engineer:United-Kingdom'],
  activeJobs: 1,
  savedMatches: 0,
  skippedMatches: 0,
  remainingUnmatched: 1,
  hasResume: true,
  lastRefresh: null,
}

const savedSearch = {
  id: 5,
  name: 'UK backend',
  query: 'backend',
  provider: 'jooble',
  location: 'London',
  workMode: 'ONSITE',
  postedWithinDays: 14,
  salaryOnly: true,
  minSalary: 60000,
  salaryCurrency: 'GBP',
  digestEnabled: true,
  lastDigestAt: null,
  createdAt: '2026-11-12T09:00:00',
}

/**
 * The saved-search calls are mocked at the network edge, so this test proves
 * the page sends the right shape and shows the server's answer. The feed's own
 * filters are covered by the backend tests.
 */
async function mockJobs(page: Page) {
  await page.addInitScript(() => {
    localStorage.setItem('token', 'test-token')
  })

  await page.route('**/api/sourcing/status', async (route: Route) => {
    await route.fulfill({ json: status })
  })

  await page.route('**/api/sourcing/jobs**', async (route: Route) => {
    await route.fulfill({
      json: { items: [job], page: 0, limit: 20, total: 1, hasMore: false },
    })
  })

  await page.route('**/api/saved-searches**', async (route: Route) => {
    const url = new URL(route.request().url())
    const method = route.request().method()

    if (url.pathname === '/api/saved-searches' && method === 'GET') {
      await route.fulfill({ json: [savedSearch] })
      return
    }
    if (url.pathname === '/api/saved-searches' && method === 'POST') {
      const body = route.request().postDataJSON() as Record<string, unknown>
      await route.fulfill({
        status: 201,
        json: { ...savedSearch, ...body, id: 6, lastDigestAt: null },
      })
      return
    }
    if (url.pathname === '/api/saved-searches/5' && method === 'PUT') {
      const body = route.request().postDataJSON() as Record<string, unknown>
      await route.fulfill({ json: { ...savedSearch, ...body } })
      return
    }
    if (url.pathname === '/api/saved-searches/5' && method === 'DELETE') {
      await route.fulfill({ status: 204 })
      return
    }
    if (url.pathname === '/api/saved-searches/digest/unsubscribe' && method === 'POST') {
      await route.fulfill({ json: {} })
      return
    }
    await route.fulfill({ status: 404, json: { error: 'Not mocked' } })
  })
}

test.describe('saved searches', () => {
  test('a saved search is listed and applying it fills the form', async ({ page }) => {
    await mockJobs(page)
    await page.goto('/jobs')

    const row = page.locator('.saved-search-row')
    await expect(row).toHaveCount(1)
    await expect(row.locator('.saved-search-name')).toHaveText('UK backend')
    await expect(row).toContainText('“backend” · London · Jooble · On-site')
    await expect(row).toContainText('GBP 60,000 or more a year')
    await expect(row).toContainText('Email on · nothing sent yet')

    const requested = page.waitForRequest(
      (request) =>
        request.url().includes('/api/sourcing/jobs?') &&
        request.url().includes('location=London') &&
        request.url().includes('workMode=ONSITE')
    )
    await row.getByRole('button', { name: 'Apply' }).click()
    await requested

    await expect(page.locator('.job-search-query input')).toHaveValue('backend')
    await expect(page.locator('.field', { hasText: 'Location' }).locator('input')).toHaveValue(
      'London'
    )
  })

  test('the current form is saved under a name and appears in the list', async ({ page }) => {
    await mockJobs(page)
    await page.goto('/jobs')

    await page.locator('.job-search-query input').fill('data engineer')
    await page.locator('.saved-search-save input[type="text"], .saved-search-save input:not([type])').fill(
      'India data'
    )

    const posted = page.waitForRequest(
      (request) =>
        request.url().endsWith('/api/saved-searches') && request.method() === 'POST'
    )
    await page.getByRole('button', { name: 'Save this search' }).click()
    const body = (await posted).postDataJSON() as Record<string, unknown>

    expect(body.name).toBe('India data')
    expect(body.query).toBe('data engineer')
    expect(body.digestEnabled).toBe(true)
    await expect(page.locator('.saved-search-name').first()).toHaveText('India data')
  })

  test('turning the email off keeps the search and sends the whole row', async ({ page }) => {
    await mockJobs(page)
    await page.goto('/jobs')

    const row = page.locator('.saved-search-row')
    await expect(row).toContainText('Email on')

    const updated = page.waitForRequest(
      (request) =>
        request.url().endsWith('/api/saved-searches/5') && request.method() === 'PUT'
    )
    await row.getByRole('button', { name: 'Turn email off' }).click()
    const body = (await updated).postDataJSON() as Record<string, unknown>

    expect(body.digestEnabled).toBe(false)
    // An update replaces every filter, so the row must be sent back whole.
    expect(body.name).toBe('UK backend')
    expect(body.location).toBe('London')
    expect(body.minSalary).toBe(60000)
    await expect(row).toContainText('Email off · the search is kept')
  })

  test('the unsubscribe page turns the email off only after a click', async ({ page }) => {
    await mockJobs(page)
    await page.goto('/digest/unsubscribe?token=capability-token')

    await expect(
      page.getByRole('heading', { name: 'Turn off this saved-search email?' })
    ).toBeVisible()

    const posted = page.waitForRequest(
      (request) =>
        request.url().includes('/api/saved-searches/digest/unsubscribe') &&
        request.method() === 'POST'
    )
    await page.getByRole('button', { name: 'Turn off this email' }).click()
    await posted

    await expect(page.getByRole('heading', { name: 'That email is off.' })).toBeVisible()
    await expect(page.getByRole('link', { name: 'Go to the job search' })).toBeVisible()
  })
})
