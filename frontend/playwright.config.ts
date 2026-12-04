import { defineConfig, devices } from '@playwright/test';

const packagedUrl = process.env.CASHBACK_PACKAGED_URL;
const vitePort = Number(process.env.CASHBACK_TEST_VITE_PORT ?? 5173);
if (!Number.isInteger(vitePort) || vitePort < 1024 || vitePort > 65535) {
  throw new Error('CASHBACK_TEST_VITE_PORT must be an unprivileged TCP port.');
}
const viteUrl = 'http://127.0.0.1:' + vitePort;

export default defineConfig({
  testDir: './tests',
  testIgnore: packagedUrl ? undefined : '**/packaged.spec.ts',
  fullyParallel: false,
  workers: 1,
  timeout: 45_000,
  expect: { timeout: 8_000 },
  reporter: 'list',
  use: {
    ...devices['Desktop Chrome'],
    baseURL: packagedUrl ?? viteUrl,
    channel: process.env.CASHBACK_BROWSER_CHANNEL || undefined,
  },
  webServer: packagedUrl ? undefined : {
    command: 'npm run dev -- --port ' + vitePort,
    url: viteUrl,
    reuseExistingServer: !process.env.CI,
    timeout: 20_000,
  },
});
