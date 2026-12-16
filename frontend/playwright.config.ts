import { defineConfig } from '@playwright/test';

/**
 * End-to-end tests in a real browser against the real backend and PostgreSQL.
 * Start the stack first (`docker compose up --build`, UI on :3000), then:
 *   npx playwright install chromium   # once
 *   npm run test:e2e
 * E2E_BASE_URL points at another UI; CHROME_PATH uses an installed Chrome instead of Playwright's.
 */
export default defineConfig({
  testDir: './e2e',
  timeout: 30_000,
  fullyParallel: false,
  workers: 1,
  reporter: [['list']],
  use: {
    baseURL: process.env.E2E_BASE_URL ?? 'http://localhost:3000',
    trace: 'retain-on-failure',
    launchOptions: process.env.CHROME_PATH
      ? { executablePath: process.env.CHROME_PATH, args: ['--no-sandbox'] }
      : {},
  },
});
