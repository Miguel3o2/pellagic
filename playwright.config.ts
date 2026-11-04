import { defineConfig, devices } from '@playwright/test'

// The suite runs against the production build, not the dev server. Vite's dev
// server transforms the route graph on first request; on a cold Windows/OneDrive
// checkout that took 47.5 s and once exceeded the test timeout. Built assets are
// static, so the first navigation costs the same as the last, and the smoke test
// covers what actually ships.
const baseURL = 'http://127.0.0.1:4173'

export default defineConfig({
  testDir: './e2e',
  // One worker, because these tests assert on shared navigation state and the
  // suite is small enough that parallelism buys little.
  timeout: 60_000,
  fullyParallel: false,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 2 : 0,
  workers: 1,
  reporter: process.env.CI ? [['github'], ['html', { open: 'never' }]] : 'list',
  expect: { timeout: 10_000 },
  use: {
    baseURL,
    trace: 'on-first-retry',
    screenshot: 'only-on-failure',
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
  webServer: {
    // --strictPort so a busy port fails here rather than moving to 4174 and
    // leaving baseURL pointing at nothing.
    command: 'npm run build && npm run preview -- --host 127.0.0.1 --port 4173 --strictPort',
    url: baseURL,
    reuseExistingServer: !process.env.CI,
    timeout: 240_000,
  },
})
