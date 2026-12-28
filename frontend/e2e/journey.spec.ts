import { expect, test, type Page } from '@playwright/test'

const passwords = {
  'demo@nexora.local': process.env.NEXORA_DEMO_PASSWORD ?? '',
  'admin@nexora.local': process.env.NEXORA_ADMIN_PASSWORD ?? '',
}
type Account = keyof typeof passwords

async function logIn(page: Page, email: Account, secret = passwords[email]) {
  await page.goto('/#login')
  await page.getByLabel('Email').fill(email)
  await page.getByLabel('Password').fill(secret)
  await page.locator('main form button[type=submit]').click()
}

async function loggedIn(page: Page, email: Account) {
  await logIn(page, email)
  await expect(page.getByRole('button', { name: 'Log out' })).toBeVisible()
}

/** Every test gets a list of its own, so the tests can run side by side. */
async function newList(page: Page, products: string[]) {
  const name = `Browser test ${crypto.randomUUID()}`
  await page.goto('/#lists')
  await page.getByLabel('New list name').fill(name)
  await page.getByLabel('New list name').press('Enter')
  await expect(page.getByRole('heading', { name })).toBeVisible()
  for (const product of products) {
    await page.getByLabel('Search products to add').fill(product)
    await page.getByRole('region', { name: 'List detail' }).getByRole('button', { name: 'Search' }).click()
    await page.locator('.picker li', { hasText: product }).first().getByRole('button', { name: /^Add/ }).click()
    await expect(page.getByLabel(new RegExp(`^Quantity of .*${product}`))).toBeVisible()
  }
}

async function deleteList(page: Page) {
  page.on('dialog', (dialog) => dialog.accept())
  await page.getByRole('region', { name: 'List detail' }).getByRole('button', { name: /^Delete/ }).click()
}

test('a visitor sees what NEXORA does, with a total for every store', async ({ page }) => {
  await page.goto('/')
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Find the cheapest way to buy your groceries')
  await expect(page.getByRole('region', { name: 'Example' })).toContainText('₹')
})

test('a visitor searches the catalog and compares the offers of a product', async ({ page }) => {
  await page.goto('/#catalog')
  await page.getByLabel('Search products').fill('basmati rice')
  await page.getByRole('button', { name: 'Search', exact: true }).click()
  await page.locator('a.card', { hasText: 'Basmati Rice' }).first().click()
  await expect(page.getByRole('heading', { level: 1 })).toContainText('Basmati Rice')
  await expect(page.locator('main')).toContainText('₹')
})

test('a shopper makes a list and gets the cheapest way to buy it', async ({ page }) => {
  await loggedIn(page, 'demo@nexora.local')
  await newList(page, ['Basmati Rice', 'Sunflower Oil', 'Whole Wheat Atta'])
  await page.getByRole('button', { name: 'Find the cheapest way' }).click()

  await expect(page.locator('.optimization .summary')).toContainText(/(Buy everything from|Split the order between) .*₹/)
  const amount = async (text: string | null) => Number((text ?? '').replace(/[^\d.]/g, ''))
  const best = await amount(await page.locator('.plan-card.best .plan-total').textContent())
  expect(best).toBeGreaterThan(0)
  for (const total of await page.locator('.plan-total').allTextContents()) {
    if (total.includes('₹')) expect(await amount(total)).toBeGreaterThanOrEqual(best)
  }
  await deleteList(page)
})

test('if the comparison fails, the page says so and the list stays', async ({ page }) => {
  await loggedIn(page, 'demo@nexora.local')
  await newList(page, ['Basmati Rice'])
  await page.route('**/optimization-runs', (route) =>
    route.fulfill({ status: 503, contentType: 'application/problem+json', body: JSON.stringify({ detail: 'Please try again in a moment.' }) }),
  )
  await page.getByRole('button', { name: 'Find the cheapest way' }).click()
  await expect(page.getByRole('alert')).toContainText('Please try again in a moment.')
  await expect(page.getByLabel(/^Quantity of .*Basmati Rice/)).toBeVisible()
  await deleteList(page)
})

test('a wrong password is refused', async ({ page }) => {
  await logIn(page, 'demo@nexora.local', 'not-the-password')
  await expect(page.getByRole('alert')).toHaveText('Email or password is incorrect')
})

test('only an administrator sees the pages to manage NEXORA', async ({ page }) => {
  await loggedIn(page, 'demo@nexora.local')
  const menu = page.getByRole('navigation', { name: 'Views' })
  await expect(menu.getByText('Shopping lists')).toBeVisible()
  await expect(menu.getByText('Import CSV')).toHaveCount(0)
  await page.getByRole('button', { name: 'Log out' }).click()
  await expect(page.getByRole('button', { name: 'Log in' })).toBeVisible()
  await loggedIn(page, 'admin@nexora.local')
  await expect(menu.getByText('Import CSV')).toBeVisible()
})

test('an administrator imports a file and sees why rows were refused', async ({ page }) => {
  await loggedIn(page, 'admin@nexora.local')
  await page.goto('/#import')
  await page.getByLabel('Source').selectOption({ label: 'Demo CSV Feed (synthetic)' })
  await page.getByLabel('CSV file').setInputFiles('../samples/demo-prices.csv')
  await page.getByRole('button', { name: 'Import', exact: true }).click()
  await expect(page.getByRole('heading', { name: /^Import #/ })).toBeVisible()
  await expect(page.locator('dl.attributes div', { hasText: 'Failed' }).locator('dd')).toHaveText('4')
  // Line 14 of the sample file has a negative price.
  await expect(page.getByRole('row', { name: /CSV-2011/ })).toContainText('must be a non-negative amount')
})

for (const view of ['home', 'catalog', 'listings', 'mandi', 'login']) {
  test(`on a phone, ${view} fits the screen`, async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 })
    await page.goto(`/#${view}`)
    await page.waitForLoadState('networkidle')
    expect(await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)).toBeLessThanOrEqual(0)
  })
}
