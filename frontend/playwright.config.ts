import { defineConfig, devices } from '@playwright/test';

const engine = process.env.CASHBACK_BROWSER_ENGINE ?? 'chromium';
const profiles = { chromium: 'Desktop Chrome', firefox: 'Desktop Firefox', webkit: 'Desktop Safari' } as const;
if (engine !== 'chromium' && engine !== 'firefox' && engine !== 'webkit') {
  throw new Error('CASHBACK_BROWSER_ENGINE must be chromium, firefox or webkit.');
}

const packagedUrl = process.env.CASHBACK_PACKAGED_URL || undefined;
const loopbackTls = process.env.CASHBACK_CI_LOOPBACK_TLS === '1';
if (loopbackTls && (process.env.CASHBACK_SYNTHETIC_DEMO_TEST !== '1' ||
  !/^https:\/\/127\.0\.0\.1:\d+$/.test(packagedUrl ?? ''))) {
  throw new Error('Ephemeral CI TLS is limited to the synthetic HTTPS loopback origin.');
}
const vitePort = Number(process.env.CASHBACK_TEST_VITE_PORT ?? 5173);
if (!Number.isInteger(vitePort) || vitePort < 1024 || vitePort > 65535) {
  throw new Error('CASHBACK_TEST_VITE_PORT must be an unprivileged TCP port.');
}
const viteUrl = 'http://127.0.0.1:' + vitePort;

export default defineConfig({
  testDir: './tests',
  testMatch: process.env.CASHBACK_SYNTHETIC_DEMO_TEST === '1' ? '**/synthetic-demo.spec.ts' : '**/*.spec.ts',
  testIgnore: process.env.CASHBACK_SYNTHETIC_DEMO_TEST === '1' ? undefined :
    packagedUrl ? '**/synthetic-demo.spec.ts' : ['**/packaged.spec.ts', '**/synthetic-demo.spec.ts'],
  fullyParallel: false,
  workers: 1,
  timeout: 45_000,
  expect: { timeout: 8_000 },
  reporter: 'list',
  use: {
    ...devices[profiles[engine]],
    baseURL: packagedUrl ?? viteUrl,
    channel: process.env.CASHBACK_BROWSER_CHANNEL || undefined,
    // The synthetic CI server uses a fresh, private self-signed certificate.
    ignoreHTTPSErrors: loopbackTls,
  },
  webServer: packagedUrl ? undefined : {
    command: 'npm run dev -- --port ' + vitePort,
    url: viteUrl,
    reuseExistingServer: !process.env.CI,
    timeout: 20_000,
  },
});
