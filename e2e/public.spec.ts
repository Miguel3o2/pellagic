import { expect, test } from '@playwright/test'

const ABOUT_HEADING = 'A clear reading of open water.'

test.describe('public navigation', () => {
  test('About opens from the primary nav at the top', async ({ page }) => {
    await page.goto('/')
    await page.evaluate(() => window.scrollTo(0, document.body.scrollHeight))

    await page.locator('nav a[href="/about"]').click()

    await expect(page).toHaveURL(/\/about$/)
    await expect(page.locator('h1')).toHaveText(ABOUT_HEADING)
    await expect.poll(() => page.evaluate(() => window.scrollY)).toBeLessThan(100)
  })

  test('About opens from the footer at the top', async ({ page }) => {
    await page.goto('/')
    await page.evaluate(() => window.scrollTo(0, document.body.scrollHeight))

    await page.locator('footer a[href="/about"]').click()

    await expect(page).toHaveURL(/\/about$/)
    await expect(page.locator('h1')).toHaveText(ABOUT_HEADING)
    await expect.poll(() => page.evaluate(() => window.scrollY)).toBeLessThan(100)
  })

  test('DPA opens from the footer at the top', async ({ page }) => {
    await page.goto('/')
    await page.evaluate(() => window.scrollTo(0, document.body.scrollHeight))

    await page.locator('footer a[href="/dpa"]').click()

    await expect(page).toHaveURL(/\/dpa$/)
    await expect(page).toHaveTitle('Data Processing Addendum — Pelagic')
    await expect(page.locator('h1')).toHaveText('Data Processing Addendum')
    await expect.poll(() => page.evaluate(() => window.scrollY)).toBeLessThan(100)
  })

  test('the about-us alias redirects to about', async ({ page }) => {
    await page.goto('/about-us')

    await expect(page).toHaveURL(/\/about$/)
    await expect(page.locator('h1')).toHaveText(ABOUT_HEADING)
  })

  test('the mobile menu reaches About', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 })
    await page.goto('/')

    await page.locator('.nav-toggle').click()
    await page.locator('nav a[href="/about"]').click()

    await expect(page).toHaveURL(/\/about$/)
    await expect(page.locator('h1')).toHaveText(ABOUT_HEADING)
    await expect.poll(() => page.evaluate(() => window.scrollY)).toBeLessThan(100)
  })

  test('Method hash links still scroll to their section', async ({ page }) => {
    await page.goto('/method#scoring')

    await expect(page.locator('#scoring')).toBeVisible()
    await expect.poll(() => page.evaluate(() => window.scrollY)).toBeGreaterThan(100)
  })
})

test.describe('About content', () => {
  test('renders the audience cards and the FAQ', async ({ page }) => {
    await page.goto('/about')

    await expect(page.locator('.about-hero .eyebrow')).toHaveText('About us')
    await expect(page.locator('.about-audience-card')).toHaveCount(3)
    await expect(page.locator('.about-faq-item')).toHaveCount(5)

    const firstFaq = page.locator('.about-faq-item').first()
    await firstFaq.locator('summary').click()
    await expect(firstFaq).toHaveJSProperty('open', true)
  })

  test('sets route metadata and a canonical URL', async ({ page }) => {
    await page.goto('/about')

    await expect(page).toHaveTitle('About us — Pelagic')
    await expect(page.locator('meta[name="robots"]')).toHaveAttribute('content', 'index, follow')
    await expect(page.locator('link[rel="canonical"]')).toHaveAttribute('href', /\/about$/)
    await expect(page.locator('meta[property="og:title"]')).toHaveAttribute('content', 'About us — Pelagic')
  })

  test('keeps private routes out of search results', async ({ page }) => {
    await page.goto('/login')

    await expect(page).toHaveTitle('Sign in — Pelagic')
    await expect(page.locator('meta[name="robots"]')).toHaveAttribute('content', 'noindex, nofollow')
  })
})
