import { defineConfig, devices } from '@playwright/test';

/** Auth traces contain credentials and response tokens, so tracing is deliberately disabled. */
export default defineConfig({
  testDir: './e2e',
  fullyParallel: false,
  forbidOnly: !!process.env['CI'],
  retries: 0,
  workers: 1,
  reporter: 'line',
  timeout: 30_000,
  expect: { timeout: 8_000 },
  use: {
    ...devices['Desktop Chrome'],
    baseURL: 'http://localhost:4200',
    trace: 'off',
    video: 'off',
    screenshot: 'off',
    launchOptions: process.env['PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH']
      ? { executablePath: process.env['PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH'] }
      : {},
  },
  projects: [
    { name: 'chromium-mocked', testMatch: /(?:auth|visual|catalog|trade|inventory)\.mock\.spec\.ts/ },
    ...(process.env['ELECTROMART_E2E_REAL'] === '1'
      ? [{ name: 'chromium-real-backend', testMatch: /(auth|catalog|trade|procurement)\.real\.spec\.ts/ }]
      : []),
  ],
  webServer: {
    command: 'npm run start',
    url: 'http://localhost:4200',
    reuseExistingServer: !process.env['CI'],
    timeout: 120_000,
  },
});
