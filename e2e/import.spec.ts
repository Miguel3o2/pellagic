import { expect, test, type Page } from '@playwright/test'

const CSV = `jobTitle,company,location,jobUrl,easyApply,postedAt
Senior Product Designer,Northstar,Remote,https://example.com/roles/1,true,2026-11-08
Staff Engineer,Current,London,https://example.com/roles/2,false,2026-11-07`

async function mockImport(page: Page) {
  await page.addInitScript(() => {
    localStorage.setItem('token', 'test-token')
  })

  let body: unknown = null
  await page.route('**/api/tracker/import', async (route) => {
    body = route.request().postDataJSON()
    await route.fulfill({
      json: { total: 2, created: 2, updated: 0, failed: 0, errors: [] },
    })
  })

  return () => body
}

test.describe('role import', () => {
  test('previews a CSV and sends the mapped rows to the tracker', async ({ page }) => {
    const requestBody = await mockImport(page)
    await page.goto('/jobs/import')

    await expect(page).toHaveTitle(/Import roles/)
    await expect(page.locator('h1')).toHaveText('Bring the jobs you already found.')
    await expect(page.locator('meta[name="robots"]')).toHaveAttribute('content', 'noindex, nofollow')

    await page.getByLabel('Source').selectOption('LINKEDIN')
    await page.locator('.import-textarea').fill(CSV)

    await expect(page.locator('.import-preview h2')).toContainText('2 ready')
    await expect(page.locator('.import-table tbody tr')).toHaveCount(2)
    await expect(page.locator('.pill.easy')).toHaveCount(1)
    await expect(page.locator('.import-table tbody tr').first()).toContainText('Senior Product Designer')

    await page.getByRole('button', { name: 'Import 2 roles' }).click()

    await expect(page.locator('.status.ok')).toContainText('Imported 2 roles into your tracker.')
    await expect(page.getByRole('link', { name: 'Open tracker' })).toBeVisible()

    const sent = requestBody() as {
      source: string
      jobs: Array<Record<string, unknown>>
    }
    expect(sent.source).toBe('LINKEDIN')
    expect(sent.jobs).toHaveLength(2)
    expect(sent.jobs[0]).toMatchObject({
      jobTitle: 'Senior Product Designer',
      company: 'Northstar',
      location: 'Remote',
      jobUrl: 'https://example.com/roles/1',
      easyApply: true,
      postedAt: '2026-11-08',
    })
    expect(sent.jobs[1]).toMatchObject({
      jobTitle: 'Staff Engineer',
      company: 'Current',
      easyApply: false,
      postedAt: '2026-11-07',
    })
  })
})
