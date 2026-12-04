import { expect, test } from '@playwright/test';
import type { Page } from '@playwright/test';
import { mkdir, readFile } from 'node:fs/promises';
import { resolve } from 'node:path';

async function enter(page: Page) {
  await page.goto('/');
  await expect(page.getByText('Fictional data only. Personal uploads are disabled.', { exact: true })).toBeVisible();
  await page.getByRole('link', { name: 'Open synthetic demo' }).click();
  await page.getByRole('button', { name: 'Start synthetic demo' }).click();
  await expect(page.getByRole('heading', { name: 'Overview' })).toBeVisible();
  const active = page.getByRole('combobox', { name: 'Active card' });
  await expect(active.locator('option:checked')).toHaveText('Harbor · Synthetic demo');
  const cookie = (await page.context().cookies()).find(item => item.name === 'JSESSIONID');
  expect(cookie).toMatchObject({ secure: true, httpOnly: true, sameSite: 'Lax' });
  const session = await (await page.request.get('/api/v1/session')).json() as { csrfHeader: string; csrfToken: string };
  return { card: await active.inputValue(), headers: { [session.csrfHeader]: session.csrfToken } };
}

test('synthetic workspace serves a fixture only, isolates visitors and preserves the February result', async ({ page, browser }) => {
  const a = await enter(page);
  const peer = await browser.newPage();
  try {
    const b = await enter(peer);
    expect(a.card).not.toBe(b.card);
    expect((await page.request.get('/api/v1/cards/' + b.card)).status()).toBe(404);
    const denied = await page.request.post('/api/v1/cards/' + a.card + '/statements', {
      headers: a.headers,
      multipart: { file: { name: 'statement.csv', mimeType: 'text/csv', buffer: Buffer.from('fictional,fixture') } },
    });
    expect(denied.status()).toBe(403);
    await page.getByLabel('Billing cycle').selectOption({ label: 'Feb 2026' });
    await expect(page.locator('.stats-grid').getByText('₹1,768', { exact: true })).toHaveCount(2);
    if (process.env.CASHBACK_DEMO_EVIDENCE === '1') {
      const dir = resolve('../evidence/screenshots');
      await mkdir(dir, { recursive: true });
      await page.evaluate(() => window.scrollTo(0, 0));
      await page.screenshot({ path: resolve(dir, 'milestone-6.4-synthetic-overview.png'), fullPage: true });
    }
    await page.goto('/#/cashback');
    await page.getByLabel('Billing cycle').selectOption({ label: 'Feb 2026' });
    const download = page.waitForEvent('download');
    await page.getByRole('button', { name: 'Download CSV report' }).click();
    expect(await readFile(await (await download).path(), 'utf8')).toContain('Expected cashback,"INR 1,768.00"');
    await page.goto('/#/statements');
    await expect(page.getByLabel('Statement file')).toHaveCount(0);
    await page.getByRole('link', { name: 'Open demo import' }).click();
    await page.getByRole('button', { name: 'Preview bundled statement' }).click();
    await expect(page.getByRole('heading', { name: 'Review statement' })).toBeVisible();
    await expect(page.getByText('14 extracted rows', { exact: false })).toBeVisible();
    if (process.env.CASHBACK_DEMO_EVIDENCE === '1') {
      await page.screenshot({ path: resolve('../evidence/screenshots/milestone-6.4-bundled-import.png') });
    }
    await page.getByRole('button', { name: 'Confirm bundled import' }).click();
    await expect(page.getByText('Import confirmed.', { exact: false })).toBeVisible();
    await page.goto('/#/demo');
    await page.getByRole('button', { name: 'Review demo reset' }).click();
    await page.getByRole('button', { name: 'Confirm demo reset' }).click();
    await expect(page.getByRole('heading', { name: 'Overview' })).toBeVisible();
    expect((await page.request.get('/api/v1/cards/' + a.card)).status()).toBe(404);
    expect((await peer.request.get('/api/v1/cards/' + b.card)).status()).toBe(200);
  } finally {
    await peer.close();
  }
});
