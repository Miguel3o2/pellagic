import { expect, test, type Page, type Route } from '@playwright/test'

const subscription = {
  plan: 'STARTER',
  status: 'ACTIVE',
  automationEnabled: true,
  approvalRequired: true,
  unattendedAllowed: false,
  cancelAtPeriodEnd: false,
  billingPeriodEnd: null,
  billingManaged: false,
  monthlyAllowance: 200,
  used: 12,
  inFlight: 2,
  remaining: 186,
  dailyLimit: 22,
  dailyUsed: 3,
  periodStart: '2026-11-01T00:00:00',
  periodEnd: '2026-11-30T23:59:59',
}

const pendingTask = {
  id: 1,
  trackedJobId: 41,
  jobTitle: 'Staff ML Engineer',
  company: 'Northwind',
  jobUrl: 'https://example.com/jobs/41',
  runId: 91,
  channel: 'EXTENSION',
  state: 'PENDING_APPROVAL',
  attempts: 0,
  lastError: null,
  leaseUntil: null,
  createdAt: '2026-11-03T09:12:00',
  updatedAt: '2026-11-03T09:12:00',
}

const queuedTask = {
  ...pendingTask,
  id: 2,
  trackedJobId: 42,
  jobTitle: 'Senior Search Engineer',
  company: 'Contoso',
  runId: 92,
  state: 'QUEUED',
}

const packet = {
  trackedJobId: 41,
  jobTitle: 'Staff ML Engineer',
  company: 'Northwind',
  location: 'Remote (EU)',
  jobUrl: 'https://example.com/jobs/41',
  resumeId: 7,
  resumeName: 'priya-raman.txt',
  resumeContent: 'Priya Raman\nSearch and ranking engineer\nBuilt retrieval systems.',
  resumeHash: 'abc123def4567890',
  coverLetter: 'I build retrieval systems that keep precision under load.',
  answers: [{ question: 'Are you authorised to work in the EU?', answer: 'Yes.' }],
  channel: 'EXTENSION',
  preparedAt: '2026-11-03T09:12:00',
}

const detail = {
  task: pendingTask,
  application: {
    run: {
      id: 91,
      trackedJobId: 41,
      jobTitle: 'Staff ML Engineer',
      company: 'Northwind',
      jobUrl: 'https://example.com/jobs/41',
      channel: 'EXTENSION',
      state: 'CONFIRMED',
      attempt: 0,
      packetHash: 'abc123def4567890',
      resumeId: 7,
      resumeName: 'priya-raman.txt',
      failureReason: null,
      createdAt: '2026-11-03T09:12:00',
      confirmedAt: '2026-11-03T09:12:00',
      submittedAt: null,
    },
    packet,
  },
}

async function mockDashboard(page: Page) {
  await page.addInitScript(() => {
    localStorage.setItem('token', 'test-token')
  })

  await page.route('**/api/config', async (route: Route) => {
    await route.fulfill({
      json: {
        aiEditor: false,
        trainingCorpus: {
          enabled: false,
          retentionDays: 365,
          consentVersion: '2026-10-30',
          minSamples: 20,
          minGroup: 5,
          minLift: 3,
        },
        billing: { enabled: false },
      },
    })
  })

  await page.route('**/api/subscription**', async (route: Route) => {
    if (route.request().method() === 'PATCH') {
      const body = route.request().postDataJSON() as { enabled?: boolean; requireApproval?: boolean }
      await route.fulfill({
        json: {
          ...subscription,
          automationEnabled: body.enabled ?? subscription.automationEnabled,
          approvalRequired: body.requireApproval ?? subscription.approvalRequired,
        },
      })
      return
    }
    await route.fulfill({ json: subscription })
  })

  await page.route('**/api/automation/tasks**', async (route: Route) => {
    const url = new URL(route.request().url())
    const method = route.request().method()

    if (url.pathname === '/api/automation/tasks') {
      await route.fulfill({ json: [pendingTask, queuedTask] })
      return
    }
    if (url.pathname === '/api/automation/tasks/1') {
      await route.fulfill({ json: detail })
      return
    }
    if (url.pathname === '/api/automation/tasks/1/approve' && method === 'POST') {
      await route.fulfill({ json: { ...pendingTask, state: 'QUEUED' } })
      return
    }
    if (url.pathname === '/api/automation/tasks/1/skip' && method === 'POST') {
      await route.fulfill({ json: { ...pendingTask, state: 'SKIPPED', lastError: 'Not this one.' } })
      return
    }
    await route.fulfill({ status: 404, json: { error: 'Not mocked' } })
  })
}

test.describe('account control room', () => {
  test('the dashboard root opens the automation queue', async ({ page }) => {
    await mockDashboard(page)
    await page.goto('/dashboard')

    await expect(page).toHaveURL(/\/dashboard\/automation$/)
    await expect(page.locator('h1')).toContainText('what still needs your eyes')
    await expect(page).toHaveTitle('Automation queue — Pelagic')
    await expect(page.locator('meta[name="robots"]')).toHaveAttribute('content', 'noindex, nofollow')
  })

  test('the queue shows quota, state, and filters', async ({ page }) => {
    await mockDashboard(page)
    await page.goto('/dashboard/automation')

    await expect(page.locator('.dash-metric')).toHaveCount(4)
    await expect(page.locator('.dash-metric').first()).toContainText('186')
    await expect(page.locator('.queue-row')).toHaveCount(2)
    await expect(page.locator('.queue-pill.review')).toHaveText('Waiting for you')

    await page.getByRole('button', { name: /Waiting for you/ }).click()
    await expect(page.locator('.queue-row')).toHaveCount(1)
    await expect(page.locator('.queue-row h3')).toHaveText('Staff ML Engineer')
  })

  test('the packet drawer shows the frozen text and releases it', async ({ page }) => {
    await mockDashboard(page)
    await page.goto('/dashboard/automation')

    await page.getByRole('button', { name: 'Review packet' }).click()
    const drawer = page.getByRole('dialog')
    await expect(drawer).toBeVisible()
    await expect(drawer).toContainText('I build retrieval systems')
    await expect(drawer).toContainText('Built retrieval systems.')
    await expect(drawer).toContainText('Are you authorised to work in the EU?')
    await expect(drawer).toContainText('Trust summary')
    await expect(drawer).toContainText('No resume edits')
    await expect(drawer).toContainText('No sensitive answers')

    await drawer.getByRole('button', { name: 'Approve and queue' }).click()
    await expect(drawer.locator('.queue-pill.queued')).toHaveText('Queued')
    await expect(page.locator('.status.ok')).toContainText('is queued')
  })

  test('the billing alias opens the plan page and stays visibly disconnected', async ({ page }) => {
    await mockDashboard(page)
    await page.goto('/billing')

    await expect(page).toHaveURL(/\/dashboard\/subscription$/)
    await expect(page.locator('h1')).toHaveText('The allowance, and what may spend it.')
    await expect(page.getByText('Starter', { exact: true })).toBeVisible()
    await expect(page.getByText(/Billing is not connected on this server/)).toBeVisible()
    await expect(page.getByText(/Review is required during launch/)).toBeVisible()
    await expect(page.getByRole('button', { name: 'Manage billing' })).toHaveCount(0)
  })
})
