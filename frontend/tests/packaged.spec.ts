import { expect, test } from '@playwright/test';
import { readFile } from 'node:fs/promises';

const credentialPath = process.env.CASHBACK_TEST_CREDENTIAL_FILE;
type Credentials = { login: string; password: string };

async function credentials() {
  if (!credentialPath) throw new Error('Supply an owner-only synthetic curator credential file.');
  return JSON.parse(await readFile(credentialPath, 'utf8')) as Credentials;
}

test('packaged shell serves hashed assets and reloads protected hash routes on the same origin', async ({ page, request, baseURL }) => {
  const shell = await request.get('/');
  expect(shell.status()).toBe(200);
  expect(shell.headers()['cache-control']).toContain('no-cache');
  expect(shell.headers()['x-frame-options']).toBe('DENY');
  expect(shell.headers()['x-content-type-options']).toBe('nosniff');
  expect(shell.headers()['content-security-policy']).toContain("frame-ancestors 'none'");
  expect(shell.headers()['content-security-policy']).toContain("script-src 'self'");
  expect(shell.headers()['content-security-policy']).toContain("connect-src 'self'");
  expect(shell.headers()['content-security-policy']).not.toContain("'unsafe-inline'");

  const paths = [...(await shell.text()).matchAll(/(?:src|href)="(\/assets\/[^"]+)"/g)].map(match => match[1]);
  expect(paths).toEqual(expect.arrayContaining([expect.stringMatching(/\.js$/), expect.stringMatching(/\.css$/)]));
  for (const path of paths) {
    const asset = await request.get(path);
    expect(asset.ok()).toBe(true);
    expect(asset.headers()['cache-control']).toContain('immutable');
    expect(asset.headers()['x-content-type-options']).toBe('nosniff');
    expect(asset.headers()['content-type']).toMatch(path.endsWith('.css') ? /text\/css/ : /javascript/);
  }

  const securityErrors: string[] = [];
  const failedRequests: string[] = [];
  page.on('console', message => {
    if (/Content Security Policy|Refused to (?:load|apply|execute|connect)/i.test(message.text())) securityErrors.push(message.text());
  });
  page.on('request', network => {
    if (new URL(network.url()).origin !== baseURL) failedRequests.push(network.url());
  });

  const person = await credentials();
  await page.goto('/#/cashback');
  await page.getByLabel('Login', { exact: true }).fill(person.login);
  await page.getByLabel('Password', { exact: true }).fill(person.password);
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Cashback analysis' })).toBeVisible();
  await page.reload();
  await expect(page.getByRole('heading', { name: 'Cashback analysis' })).toBeVisible();
  expect(securityErrors).toEqual([]);
  expect(failedRequests).toEqual([]);
});

test('packaged origin enforces session and CSRF boundaries and exposes no private paths', async ({ request }) => {
  const anonymous = await request.get('/api/v1/cards');
  expect(anonymous.status()).toBe(401);
  expect(anonymous.headers()['content-type']).toContain('application/problem+json');
  const session = await request.get('/api/v1/session');
  expect(session.headers()['cache-control']).toContain('no-store');
  expect(session.headers()['content-security-policy']).toContain("default-src 'none'");
  const cookie = (await request.storageState()).cookies.find(item => item.name === 'JSESSIONID');
  expect(cookie).toMatchObject({ httpOnly: true, sameSite: 'Lax' });

  const data = await credentials();
  const denied = await request.post('/api/v1/session', { data });
  expect(denied.status()).toBe(403);

  const { csrfHeader, csrfToken } = await session.json() as { csrfHeader: string; csrfToken: string };
  const auth = await request.post('/api/v1/session', { data, headers: { [csrfHeader]: csrfToken } });
  expect(auth.ok()).toBe(true);
  expect((await request.get('/api/v1/cards')).status()).toBe(200);

  for (const path of ['/api/v1/unknown', '/.env', '/.env.example', '/application.yml', '/pom.xml',
    '/local-data/quarantine/.digest-key', '/assets/.env', '/assets/statement.csv', '/fixtures/synthetic/reconciliation/statement.csv']) {
    const response = await request.get(path);
    expect(response.status()).toBe(404);
    expect(response.headers()['content-type'] ?? '').not.toContain('text/html');
  }
});
