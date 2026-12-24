import { defineConfig } from '@playwright/test'

/**
 * Browser tests against a running NEXORA with the demo data (docs/testing.md). They create their own shopping lists and
 * import the sample file, so never point them at the live site.
 */
export default defineConfig({
  testDir: 'e2e',
  outputDir: 'node_modules/.tmp/e2e',
  forbidOnly: !!process.env.CI,
  timeout: 20_000,
  reporter: 'list',
  use: {
    baseURL: process.env.NEXORA_URL ?? 'http://localhost:8080',
    screenshot: 'only-on-failure',
  },
})
