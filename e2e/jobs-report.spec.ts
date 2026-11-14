import { expect, test, type Page, type Route } from '@playwright/test'

const job = {
  id: 1,
  provider: 'greenhouse',
  board: 'acme',
  company: 'Acme',
  title: 'Staff Backend Engineer',
  location: 'London',
  jobUrl: 'https://example.com/jobs/1',
  department: 'Engineering',
  employmentType: 'Full-time',
  remote: false,
  workMode: 'ONSITE',
  salaryText: null,
  salaryMin: null,
  salaryMax: null,
  salaryCurrency: null,
  salaryPeriod: null,
  salaryAnnualMin: null,
  salaryAnnualMax: null,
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
  boards: ['greenhouse:acme'],
  activeJobs: 1,
  savedMatches: 0,
  skippedMatches: 0,
  remainingUnmatched: 1,
  hasResume: true,
  lastRefresh: null,
}

/**
 * A report is account-scoped: the card stays put until the next read, and the
 * detail panel offers an undo. These mocks assert the page sends the right
 * method and shows the server's answer; the account isolation is covered by the
 * backend tests.
 */
async function mockSourcing(page: Page) {
  await page.addInitScript(() => {
    localStorage.setItem('token', 'test-token')
  })

  let reported = false

  await page.route('**/api/sourcing/**', async (route: Route) => {
    const url = new URL(route.request().url())
    const method = route.request().method()

    if (url.pathname === '/api/sourcing/status') {
      await route.fulfill({ json: status })
      return
    }
    if (url.pathname === '/api/sourcing/jobs' && method === 'GET') {
      await route.fulfill({
        json: { items: reported ? [] : [job], page: 0, limit: 20, total: reported ? 0 : 1, hasMore: false },
      })
      return
    }
    if (url.pathname === '/api/sourcing/jobs/1' && method === 'GET') {
      await route.fulfill({
        json: {
          job,
          description: 'Build and run the backend.',
          matchReason: null,
          active: true,
          reportedExpired: reported,
        },
      })
      return
    }
    if (url.pathname === '/api/sourcing/jobs/1/report-expired') {
      reported = method === 'POST'
      await route.fulfill({ json: { ok: true } })
      return
    }
    await route.fulfill({ status: 404, json: { error: 'Not mocked' } })
  })

  await page.route('**/api/saved-searches**', async (route: Route) => {
    await route.fulfill({ json: [] })
  })
}

test.describe('report a closed posting', () => {
  test('the report hides the role from the feed and can be undone', async ({ page }) => {
    await mockSourcing(page)
    await page.goto('/jobs')

    await expect(page.getByRole('heading', { name: 'Staff Backend Engineer' })).toBeVisible()
    await page.getByRole('button', { name: 'Details' }).click()

    await expect(page.getByRole('button', { name: 'Report as closed' })).toBeVisible()
    await expect(page.getByText('does not close a posting for anyone else')).toBeVisible()

    const posted = page.waitForRequest(
      (request) =>
        request.url().endsWith('/api/sourcing/jobs/1/report-expired') &&
        request.method() === 'POST'
    )
    await page.getByRole('button', { name: 'Report as closed' }).click()
    await posted

    await expect(page.getByRole('button', { name: 'Undo report' })).toBeVisible()
    await expect(page.getByText('Reported closed')).toBeVisible()

    const deleted = page.waitForRequest(
      (request) =>
        request.url().endsWith('/api/sourcing/jobs/1/report-expired') &&
        request.method() === 'DELETE'
    )
    await page.getByRole('button', { name: 'Undo report' }).click()
    await deleted

    await expect(page.getByRole('button', { name: 'Report as closed' })).toBeVisible()
    await expect(page.getByText('Reported closed')).toHaveCount(0)
  })
})
