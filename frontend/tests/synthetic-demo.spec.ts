import { expect, test } from '@playwright/test';
import type { Page } from '@playwright/test';
import { mkdir, readFile, writeFile } from 'node:fs/promises';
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
    await page.getByLabel('Cashback status').selectOption('POTENTIAL_DISCREPANCY');
    await page.getByLabel('Refund status').selectOption('POTENTIAL_DISCREPANCY');
    await expect(page.locator('.stats-grid').getByText('₹1,768', { exact: true })).toHaveCount(2);
    if (process.env.CASHBACK_DEMO_EVIDENCE === '1') {
      const dir = resolve('../evidence/screenshots');
      await mkdir(dir, { recursive: true });
      await page.evaluate(() => window.scrollTo(0, 0));
      await page.screenshot({ path: resolve(dir, 'milestone-6.5-synthetic-overview.png'), fullPage: true });
    }
    await page.getByRole('table').getByRole('link', { name: 'View evidence for cashback in Feb 2026' }).click();
    await expect(page.getByRole('heading', { name: 'Cashback evidence' })).toBeVisible();
    await expect(page.locator('.stat-strip').getByText('₹1,768.00', { exact: true })).toHaveCount(2);
    await page.getByRole('link', { name: 'Prepare complaint draft' }).click();
    await expect(page.getByLabel('Message')).toHaveValue(/1768\.00/);
    await expect(page.getByRole('button', { name: 'Send email' })).toHaveCount(0);

    await page.goto('/#/cashback');
    await page.getByLabel('Cycle start').fill('2026-02-01');
    await page.getByLabel('As-of date').fill('2026-03-06');
    await page.getByRole('button', { name: 'Run reconciliation' }).click();
    await expect(page.getByText('Reconciliation complete.', { exact: true })).toBeVisible();
    await page.getByLabel('Billing cycle').selectOption({ label: 'Feb 2026' });
    const download = page.waitForEvent('download');
    await page.getByRole('button', { name: 'Download CSV report' }).click();
    const csv = await readFile(await (await download).path(), 'utf8');
    expect(csv).toContain('Expected cashback,"INR 1,768.00"');
    expect(csv).toContain('Actual credited cashback,INR 0.00');
    expect(csv).toContain('Potential cashback discrepancy,"INR 1,768.00"');
    const pdfDownload = page.waitForEvent('download');
    await page.getByRole('button', { name: 'Download PDF report' }).click();
    expect((await readFile(await (await pdfDownload).path())).subarray(0, 5).toString('ascii')).toBe('%PDF-');

    await page.goto('/#/refunds');
    await expect(page.getByText('Expected ₹500.00 · Received ₹200.00', { exact: false })).toBeVisible();
    await page.goto('/#/dashboard');
    await expect(page.getByRole('heading', { name: 'Execution history' })).toBeVisible();
    await page.getByLabel('Enable monthly reconciliation').check();
    await page.getByRole('button', { name: 'Save automation settings' }).click();
    await expect(page.getByText('Automation settings saved.', { exact: true })).toBeVisible();
    const marker = process.env.CASHBACK_CLOSURE_AUTOMATION_MARKER;
    if (marker) {
      await writeFile(marker, a.card);
      await expect.poll(async () => {
        await page.getByRole('button', { name: 'Refresh history' }).click();
        return page.getByText('2026-02-01 to 2026-03-01 (exclusive) · Attempt 1').isVisible();
      }, { timeout: 12_000 }).toBe(true);
      await expect(page.getByText('Succeeded', { exact: true }).first()).toBeVisible();
    } else {
      await expect(page.getByText('No scheduled executions yet.')).toBeVisible();
    }
    await page.getByLabel('Enable monthly reconciliation').uncheck();
    await page.getByRole('button', { name: 'Save automation settings' }).click();
    await expect(page.getByText('Disabled', { exact: true })).toBeVisible();

    await page.goto('/#/statements');
    await expect(page.getByLabel('Statement file')).toHaveCount(0);
    await page.getByRole('link', { name: 'Open demo import' }).click();
    await page.getByRole('button', { name: 'Preview bundled statement' }).click();
    await expect(page.getByRole('heading', { name: 'Review statement' })).toBeVisible();
    await expect(page.getByText('14 extracted rows', { exact: false })).toBeVisible();
    if (process.env.CASHBACK_DEMO_EVIDENCE === '1') {
      await page.screenshot({ path: resolve('../evidence/screenshots/milestone-6.5-bundled-import.png') });
    }
    await page.getByRole('button', { name: 'Confirm bundled import' }).click();
    await expect(page.getByText('Import confirmed.', { exact: false })).toBeVisible();
    await expect(page.getByRole('combobox', { name: 'Active card' }).locator('option:checked')).toHaveText('Synthetic import practice');
    await page.goto('/#/demo');
    await page.getByRole('button', { name: 'Preview bundled statement' }).click();
    await expect(page.getByText('This bundled statement is already confirmed. No duplicate rows were added.')).toBeVisible();
    await expect(page.getByRole('link', { name: 'Open confirmed bundled import' })).toBeVisible();
    await page.getByRole('button', { name: 'Review demo reset' }).click();
    await page.getByRole('button', { name: 'Confirm demo reset' }).click();
    await expect(page.getByRole('heading', { name: 'Overview' })).toBeVisible();
    expect((await page.request.get('/api/v1/cards/' + a.card)).status()).toBe(404);
    expect((await peer.request.get('/api/v1/cards/' + b.card)).status()).toBe(200);
  } finally {
    await peer.close();
  }
});
