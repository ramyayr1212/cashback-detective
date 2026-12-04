import AxeBuilder from '@axe-core/playwright';
import { expect, test } from '@playwright/test';
import type { Browser, Page } from '@playwright/test';
import { mkdir, readFile, writeFile } from 'node:fs/promises';
import { resolve } from 'node:path';

const label = 'Harbor · Synthetic demo';
const unverified = 'Unverified policy · Synthetic data';
const evidence = resolve('../evidence/screenshots');
const evidencePrefix = process.env.CASHBACK_EVIDENCE_PREFIX ?? 'milestone-4.4';
if (!/^milestone-[0-9]+\.[0-9]+$/.test(evidencePrefix)) {
  throw new Error('CASHBACK_EVIDENCE_PREFIX must use the milestone-N.N format.');
}
const credentialPath = process.env.CASHBACK_TEST_CREDENTIAL_FILE;
type Credentials = { login: string; password: string };

async function credentials(): Promise<Credentials> {
  if (!credentialPath) throw new Error('Supply CASHBACK_TEST_CREDENTIAL_FILE for a local synthetic curator.');
  return JSON.parse(await readFile(credentialPath, 'utf8')) as Credentials;
}

async function login(page: Page, destination = '/dashboard') {
  const person = await credentials();
  await page.goto('/#' + destination);
  await page.getByLabel('Login', { exact: true }).fill(person.login);
  await page.getByLabel('Password', { exact: true }).fill(person.password);
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();
  await expect(page.getByRole('combobox', { name: 'Active card' })).toBeVisible();
}

async function open(page: Page, route: string) {
  await page.evaluate(path => { window.location.hash = path; }, route);
}

async function demoCard(page: Page, name = label) {
  await page.getByRole('combobox', { name: 'Active card' }).selectOption({ label: name });
}

async function prepareDemo(browser: Browser) {
  const page = await browser.newPage();
  try {
    await login(page, '/demo');
    await page.getByRole('button', { name: 'Load synthetic demo' }).click();
    await expect(page.getByRole('heading', { name: 'Overview', exact: true })).toBeVisible();
    await expect(page.getByRole('heading', { name: 'Monthly cashback' })).toBeVisible();
  } finally { await page.close(); }
}

test('landing and authentication expose the synthetic entry and handle session expiry', async ({ page }) => {
  const person = await credentials();
  await page.goto('/');
  await expect(page.getByRole('heading', { name: 'Know where your rewards stand.' })).toBeVisible();
  await page.getByRole('link', { name: 'Open synthetic demo' }).click();
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();
  await page.getByLabel('Login', { exact: true }).fill(person.login);
  await page.getByLabel('Password', { exact: true }).fill('invalid-test-only');
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('incorrect');
  await page.getByLabel('Password', { exact: true }).fill(person.password);
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Synthetic demonstration' })).toBeVisible();
  await page.context().clearCookies();
  await open(page, '/dashboard');
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();
  await expect(page.getByText('Your session ended. Please sign in again.')).toBeVisible();
  expect(await page.evaluate(() => window.localStorage.length)).toBe(0);
});

test('statement upload validates inputs, reviews an unresolved row and detects a duplicate', async ({ page }) => {
  await login(page, '/settings');
  const nickname = 'Synthetic upload test ' + crypto.randomUUID().slice(0, 8);
  await page.getByLabel('Nickname').fill(nickname);
  await page.getByRole('button', { name: 'Add card' }).click();
  await expect(page.getByRole('combobox', { name: 'Active card' })).toContainText(nickname);
  await page.getByRole('combobox', { name: 'Active card' }).selectOption({ label: nickname });
  await open(page, '/statements');
  const upload = page.getByRole('button', { name: 'Upload statement' });
  const file = page.getByLabel('Statement file');
  await file.setInputFiles({ name: 'wrong.txt', mimeType: 'text/plain', buffer: Buffer.from('fictional') });
  await upload.click();
  await expect(page.getByRole('alert')).toContainText('supported text PDF');
  await file.setInputFiles({ name: 'empty.csv', mimeType: 'text/csv', buffer: Buffer.alloc(0) });
  await upload.click();
  await expect(page.getByRole('alert')).toContainText('selected file is empty');
  const fixture = Buffer.from('posted_on,purchase_on,description,amount,kind,reference\n2026-11-10,,Synthetic Studio,100.123,PURCHASE,DEMO_FIX\n');
  await file.setInputFiles({ name: 'review.csv', mimeType: 'text/csv', buffer: fixture });
  await upload.click();
  await expect(page.getByText('File received.', { exact: false })).toBeVisible();
  await page.getByRole('link', { name: 'Open import' }).click();
  await expect(page.getByText('Unresolved row')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Confirm import' })).toBeDisabled();
  await page.getByRole('button', { name: 'Review row' }).click();
  await page.getByLabel('Posted date').fill('2026-11-10');
  await page.getByLabel('Description').fill('<mark>Synthetic Studio</mark>');
  await page.getByLabel('Signed amount (INR)').fill('100.12');
  await page.getByLabel('Issuer reference').fill('DEMO_FIX');
  await page.getByRole('button', { name: 'Save correction' }).click();
  await expect(page.getByText('<mark>Synthetic Studio</mark>', { exact: true })).toBeVisible();
  await expect(page.locator('mark')).toHaveCount(0);
  await page.getByRole('button', { name: 'Confirm import' }).click();
  await expect(page.getByText('Import confirmed.', { exact: false })).toBeVisible();
  await open(page, '/statements');
  await page.getByLabel('Statement file').setInputFiles({ name: 'identical.csv', mimeType: 'text/csv', buffer: fixture });
  await page.getByRole('button', { name: 'Upload statement' }).click();
  await expect(page.getByText('This file already exists.', { exact: false })).toBeVisible();
  await open(page, '/settings');
  const card = page.locator('.review-row').filter({ hasText: nickname });
  await card.getByRole('button', { name: 'Review card deletion' }).click();
  await card.getByLabel('Current password').fill((await credentials()).password);
  await card.getByRole('button', { name: 'Delete card', exact: true }).click();
  await expect(page.getByText('Card and associated records deleted.')).toBeVisible();
});

test('network and server errors show actionable messages and recover', async ({ page }) => {
  await login(page, '/settings');
  await page.route('**/api/v1/dashboard*', route => route.abort());
  await open(page, '/dashboard');
  await expect(page.getByRole('alert')).toContainText('could not be reached');
  await page.unroute('**/api/v1/dashboard*');
  await page.route('**/api/v1/dashboard*', route => route.fulfill({ status: 503, json: { code: 'DATA_UNAVAILABLE' } }));
  await page.getByRole('button', { name: 'Retry' }).click();
  await expect(page.getByRole('alert')).toContainText('temporarily unavailable');
  await page.unroute('**/api/v1/dashboard*');
  await page.getByRole('button', { name: 'Retry' }).click();
  await expect(page.getByRole('heading', { name: 'Cashback summary' })).toBeVisible();
});

test.describe('published synthetic data', () => {
  test.beforeAll(async ({ browser }) => { await prepareDemo(browser); });

  test('dashboard saves monthly automation settings and shows execution history', async ({ page }) => {
    await login(page);
    await demoCard(page);
    const heading = page.getByRole('heading', { name: 'Monthly reconciliation' });
    const panel = heading.locator('xpath=ancestor::section[1]');
    const toggle = page.getByLabel('Enable monthly reconciliation');
    const save = page.getByRole('button', { name: 'Save automation settings' });
    const marker = process.env.CASHBACK_AUTOMATION_FIXTURE_MARKER;
    await expect(toggle).not.toBeChecked();
    if (marker) await expect(panel.getByText('No scheduled executions yet.')).toBeVisible();
    await expect(page.getByLabel('Day of month')).toHaveValue('7');
    await expect(page.getByLabel('Local run time')).toHaveValue('09:00');
    await expect(page.getByLabel('Time zone')).toHaveValue('Asia/Kolkata');
    await toggle.check();
    await save.click();
    await expect(panel.getByText('Automation settings saved.')).toBeVisible();
    await expect(panel.getByText('Enabled', { exact: true })).toBeVisible();
    await expect(panel.getByRole('link', { name: 'Run manually' })).toHaveAttribute('href', '#/cashback');

    if (marker) {
      const card = await page.getByRole('combobox', { name: 'Active card' }).inputValue();
      await writeFile(marker, card);
      await page.getByLabel('Billing cycle').selectOption({ label: 'Feb 2026' });
      await expect(panel.getByText('₹1,768', { exact: true })).toBeVisible();
      await expect.poll(async () => {
        await panel.getByRole('button', { name: 'Refresh history' }).click();
        return await panel.getByText('2026-02-01 to 2026-03-01 (exclusive) · Attempt 1').isVisible();
      }, { timeout: 15_000 }).toBe(true);
      await expect(panel.getByText('Succeeded', { exact: true }).first()).toBeVisible();
      await mkdir(evidence, { recursive: true });
      await page.getByRole('heading', { name: 'Monthly reconciliation' }).scrollIntoViewIfNeeded();
      await panel.screenshot({ path: resolve(evidence, 'milestone-6.2-automation-history.png') });
      await page.setViewportSize({ width: 390, height: 844 });
      await page.screenshot({ path: resolve(evidence, 'milestone-6.2-automation-mobile.png'), fullPage: true });
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= 390)).toBe(true);
    }

    await toggle.uncheck();
    await save.click();
    await expect(panel.getByText('Disabled', { exact: true })).toBeVisible();
  });

  test('selected cycle downloads masked PDF and CSV reports and handles stale results', async ({ page, browserName }) => {
    await login(page, '/cashback');
    await demoCard(page);
    const report = page.getByRole('region', { name: 'Reconciliation report' });
    const select = page.getByLabel('Billing cycle');
    await select.selectOption({ label: 'Feb 2026' });
    const csvButton = report.getByRole('button', { name: 'Download CSV report' });
    const pdfButton = report.getByRole('button', { name: 'Download PDF report' });
    await csvButton.focus();
    const csvEvent = page.waitForEvent('download');
    await page.keyboard.press('Enter');
    const csv = await csvEvent;
    expect(csv.suggestedFilename()).toBe('cashback-detective-reconciliation.csv');
    const text = await readFile(await csv.path(), 'utf8');
    expect(text).toContain('Expected cashback,"INR 1,768.00"');
    expect(text).toContain('Actual credited cashback,INR 0.00');
    expect(text).toContain('Potential cashback discrepancy,"INR 1,768.00"');
    expect(text).toContain('Approved synthetic rule - fictional');
    expect(text).not.toContain('DEMO_FEB_SHORT');
    await expect(report.getByRole('status')).toContainText('CSV report download started');

    const pdfEvent = page.waitForEvent('download');
    await pdfButton.click();
    const pdf = await pdfEvent;
    expect(pdf.suggestedFilename()).toBe('cashback-detective-reconciliation.pdf');
    expect((await readFile(await pdf.path())).subarray(0, 5).toString('ascii')).toBe('%PDF-');
    await expect(report.getByRole('status')).toContainText('PDF report download started');
    if (process.env.CASHBACK_REPORT_EVIDENCE === '1' && browserName === 'chromium') {
      const exports = resolve('../evidence/exports');
      await mkdir(exports, { recursive: true });
      await mkdir(evidence, { recursive: true });
      await pdf.saveAs(resolve(exports, 'milestone-6.1-february.pdf'));
      await csv.saveAs(resolve(exports, 'milestone-6.1-february.csv'));
      await report.scrollIntoViewIfNeeded();
      await page.screenshot({ path: resolve(evidence, 'milestone-6.1-report-download.png') });
    }

    await page.route('**/api/v1/reports/reconciliation?*', route =>
      route.fulfill({ status: 409, json: { code: 'RECONCILIATION_STALE' } }));
    await csvButton.click();
    await expect(report.getByRole('alert')).toContainText('Run the cycle again');
    await select.selectOption({ label: 'Apr 2026' });
    await expect(report.getByRole('alert')).toHaveCount(0);
  });

  test('dashboard shows actual totals, a chart and February shortfall', async ({ page }) => {
    await login(page);
    await demoCard(page);
    await expect(page.getByRole('heading', { name: 'Monthly cashback' })).toBeVisible();
    await page.getByLabel('Billing cycle').selectOption({ label: 'Feb 2026' });
    await expect(page.locator('.stats-grid').getByText('₹1,768', { exact: true })).toHaveCount(2);
    await expect(page.getByRole('heading', { name: 'Refund summary' })).toBeVisible();
    expect(await page.locator('.expected-bar').first().evaluate(bar => bar.getBoundingClientRect().height)).toBeGreaterThan(0);
    await page.getByText('View chart values').click();
    await expect(page.getByText('Feb 2026 · Expected ₹1,768.00 · Credited ₹0.00')).toBeVisible();
    await expect(page.getByText('Mar 2026 · Expected ₹1,200.00 · Credited ₹600.00')).toHaveCount(0);
    await page.getByRole('button', { name: 'Reset dashboard filters' }).click();
    await expect(page.getByText('Mar 2026 · Expected ₹1,200.00 · Credited ₹600.00')).toBeVisible();
  });

  test('dashboard filters by date, status and reviewed merchant without changing cycle evidence', async ({ page, browserName }) => {
    await login(page);
    await demoCard(page);
    const cashback = page.getByLabel('Cashback status');
    const refund = page.getByLabel('Refund status');
    const cycle = page.getByLabel('Billing cycle');
    const start = page.getByLabel('Cycle starts on or after');
    const end = page.getByLabel('Cycle starts on or before');
    const merchant = page.getByRole('searchbox', { name: 'Reviewed merchant', exact: true });
    const reset = page.getByRole('button', { name: 'Reset dashboard filters' });
    const cards = page.locator('.stats-grid');
    const results = page.getByRole('table');
    const status = page.locator('.panel').filter({ has: page.getByRole('heading', { name: 'Dashboard filters' }) }).getByRole('status');

    await cashback.selectOption('PENDING');
    await expect(cards.getByText('₹300', { exact: true })).toHaveCount(2);
    await expect(results.getByText('Pending', { exact: true })).toHaveCount(1);
    await cashback.selectOption('MATCHED');
    await expect(cards.getByText('₹2,200', { exact: true })).toHaveCount(2);
    await refund.selectOption('MATCHED');
    await expect(status).toContainText('3 matching findings');
    await expect(results.getByText('Matched', { exact: true })).toHaveCount(3);

    await reset.click();
    await start.fill('2026-02-01');
    await end.fill('2026-02-01');
    await cashback.selectOption('POTENTIAL_DISCREPANCY');
    await refund.selectOption('POTENTIAL_DISCREPANCY');
    await expect(status).toContainText('3 matching findings');
    await expect(cards.getByText('₹1,768', { exact: true })).toHaveCount(2);
    await expect(page.getByText('₹850', { exact: true })).toBeVisible();
    await end.fill('2026-01-01');
    await expect(page.getByRole('alert')).toContainText('first date');
    await end.fill('2026-02-01');

    await merchant.fill('harbor');
    await merchant.press('Enter');
    await expect(status).toContainText('1 matching finding');
    await expect(cards.getByText('₹1,768', { exact: true })).toHaveCount(2);
    await expect(page.getByText('₹850', { exact: true })).toHaveCount(0);
    await expect(page.getByText('Cashback amounts remain cycle-level', { exact: false })).toBeVisible();

    if (process.env.CASHBACK_FILTER_EVIDENCE === '1' && browserName === 'chromium') {
      await mkdir(evidence, { recursive: true });
      for (const width of [1440, 390]) {
        await page.setViewportSize({ width, height: 1000 });
        await page.evaluate(() => window.scrollTo(0, 0));
        await page.screenshot({ path: resolve(evidence, `milestone-6.3-dashboard-${width}.png`), fullPage: true });
      }
    }

    await results.getByRole('link', { name: 'View evidence for cashback in Feb 2026' }).click();
    await expect(page.getByRole('heading', { name: 'Cashback evidence' })).toBeVisible();
    await page.goBack();
    await expect(merchant).toHaveValue('harbor');
    await expect(status).toContainText('1 matching finding');

    await merchant.fill('no-such-synthetic-merchant');
    await merchant.press('Enter');
    await expect(page.getByRole('heading', { name: 'No findings match these filters' })).toBeVisible();
    await expect(cards.getByText('₹0', { exact: true })).toHaveCount(0);
    await reset.focus();
    await page.keyboard.press('Enter');
    await expect(merchant).toHaveValue('');
    await expect(cycle).toHaveValue('');
    await expect(cashback).toHaveValue('');
    await expect(refund).toHaveValue('');
    await expect(start).toHaveValue('');
    await expect(end).toHaveValue('');

    await demoCard(page, unverified);
    await cashback.selectOption('INSUFFICIENT_INFORMATION');
    await expect(results.getByText('Insufficient information', { exact: true })).toHaveCount(1);
    await expect(cards.getByText('Unknown', { exact: true })).toBeVisible();
    await demoCard(page);
    await cycle.selectOption({ label: 'Feb 2026' });
    await expect(results.getByText('Refund', { exact: true })).toHaveCount(2);
    await expect(results.getByText('Cashback', { exact: true })).toHaveCount(0);
    await refund.selectOption('INSUFFICIENT_INFORMATION');
    await expect(page.getByRole('heading', { name: 'No findings match these filters' })).toBeVisible();
  });

  test('cashback findings display all statuses and rule cap evidence', async ({ page }) => {
    await login(page, '/discrepancies');
    await page.getByRole('combobox', { name: 'Active card' }).selectOption('');
    const table = page.getByRole('table');
    for (const status of ['Matched', 'Pending', 'Potential discrepancy', 'Insufficient information']) {
      await expect(table.getByText(status, { exact: true }).first()).toBeVisible();
    }
    await page.getByRole('link', { name: 'View evidence for cashback in May 2026' }).click();
    await expect(page.getByRole('heading', { name: 'Reward calculations' })).toBeVisible();
    await expect(page.getByText('Monthly cap ₹2,000.00', { exact: false })).toBeVisible();
    await open(page, '/cashback');
    await demoCard(page, unverified);
    await expect(page.getByText('Insufficient information', { exact: true })).toBeVisible();
  });

  test('refund cases show full, partial and potentially delayed credits', async ({ page }) => {
    await login(page, '/refunds');
    await demoCard(page);
    await expect(page.getByText('Synthetic return desk partial', { exact: true })).toBeVisible();
    await expect(page.getByText('Expected ₹500.00 · Received ₹200.00', { exact: false })).toBeVisible();
    await expect(page.getByText('Expected ₹800.00 · Received ₹800.00', { exact: false })).toBeVisible();
    await expect(page.getByText('Expected ₹350.00 · Received ₹0.00', { exact: false })).toBeVisible();
    await page.getByText('Synthetic return desk partial', { exact: true }).locator('../../..').getByRole('link', { name: 'View refund evidence' }).click();
    await expect(page.getByRole('heading', { name: 'Refund evidence' })).toBeVisible();
    await expect(page.getByText('₹300.00', { exact: true })).toBeVisible();
  });

  test('complaint uses the backend draft and copies it without a send action', async ({ page, context, browserName }) => {
    if (browserName === 'chromium') await context.grantPermissions(['clipboard-read', 'clipboard-write']);
    await login(page, '/discrepancies');
    await demoCard(page);
    await page.getByRole('link', { name: 'View evidence for cashback in Feb 2026' }).click();
    await page.getByRole('link', { name: 'Prepare complaint draft' }).click();
    await expect(page.getByLabel('Message')).toHaveValue(/1768\.00/);
    await page.getByRole('button', { name: 'Copy draft' }).click();
    await expect(page.getByText('Draft copied to clipboard.')).toBeVisible();
    if (browserName === 'chromium') {
      expect(await page.evaluate(() => navigator.clipboard.readText())).toContain('SYNTHETIC DEMONSTRATION');
    }
    await expect(page.getByRole('button', { name: 'Send email' })).toHaveCount(0);
  });

  test('desktop and mobile layouts are navigable and pass the scoped axe audit', async ({ page }) => {
    await page.setViewportSize({ width: 1440, height: 1050 });
    await page.goto('/');
    await expect(page.getByRole('heading', { name: 'Know where your rewards stand.' })).toBeVisible();
    expect((await new AxeBuilder({ page }).withTags(['wcag2a','wcag2aa','wcag21a','wcag21aa']).analyze()).violations).toEqual([]);
    await login(page);
    await demoCard(page);
    await expect(page.getByRole('heading', { name: 'Monthly cashback' })).toBeVisible();
    expect((await new AxeBuilder({ page }).withTags(['wcag2a','wcag2aa','wcag21a','wcag21aa']).analyze()).violations).toEqual([]);
    if (process.env.CASHBACK_CAPTURE_EVIDENCE === '1') {
      await mkdir(evidence, { recursive: true });
      await page.screenshot({ path: resolve(evidence, evidencePrefix + '-dashboard-desktop.png') });
    }
    await page.setViewportSize({ width: 390, height: 844 });
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
    await page.keyboard.press('Tab');
    await page.getByRole('button', { name: 'Open navigation' }).click();
    await expect(page.getByRole('navigation', { name: 'Mobile navigation' }).getByRole('link', { name: 'Refunds' })).toBeVisible();
    await page.getByRole('button', { name: 'Close navigation' }).click();
    expect((await new AxeBuilder({ page }).withTags(['wcag2a','wcag2aa','wcag21a','wcag21aa']).analyze()).violations).toEqual([]);
    if (process.env.CASHBACK_CAPTURE_EVIDENCE === '1') await page.screenshot({ path: resolve(evidence, evidencePrefix + '-dashboard-mobile.png'), fullPage: true });
    await page.setViewportSize({ width: 320, height: 720 });
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  });
});

test.describe('responsive and keyboard verification', () => {
  test.beforeAll(async ({ browser }) => { await prepareDemo(browser); });

  for (const width of [320, 390, 768, 1024, 1440]) {
    test(`synthetic workspace fits ${width}px`, async ({ page, browserName }) => {
      await page.setViewportSize({ width, height: 900 });
      await login(page);
      await demoCard(page);
      const fits = async () => {
        expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width);
      };

      await expect(page.getByRole('heading', { name: 'Monthly cashback' })).toBeVisible();
      await page.getByLabel('Cashback status').selectOption('PENDING');
      await expect(page.getByRole('table').getByText('Pending', { exact: true })).toBeVisible();
      await fits();
      await page.getByRole('button', { name: 'Reset dashboard filters' }).click();
      const alternative = page.getByText('View chart values', { exact: true });
      await alternative.focus();
      await page.keyboard.press('Enter');
      await expect(page.getByText('Mar 2026 · Expected ₹1,200.00 · Credited ₹600.00')).toBeVisible();
      await fits();
      if (process.env.CASHBACK_CAPTURE_MATRIX === '1') {
        await mkdir(evidence, { recursive: true });
        await page.screenshot({ path: resolve(evidence, `${evidencePrefix}-${browserName}-${width}.png`) });
      }
      if (width < 741) {
        await page.getByRole('button', { name: 'Open navigation' }).click();
        await expect(page.getByRole('navigation', { name: 'Mobile navigation' })).toBeVisible();
      } else {
        await expect(page.getByRole('navigation', { name: 'Workspace navigation' })).toBeVisible();
      }
      await page.getByRole('navigation').getByRole('link', { name: 'Discrepancies' }).click();
      await expect(page.getByRole('columnheader', { name: 'Status' })).toHaveCount(1);
      await expect(page.getByRole('table').getByText('Potential discrepancy', { exact: true }).first()).toBeVisible();
      await fits();
      await page.getByRole('link', { name: 'View evidence for cashback in Feb 2026' }).click();
      await page.getByRole('link', { name: 'Prepare complaint draft' }).click();
      await expect(page.getByLabel('Message')).toHaveValue(/1768\.00/);
      await expect(page.getByRole('button', { name: 'Send email' })).toHaveCount(0);
      await fits();
      await open(page, '/statements');
      await expect(page.getByLabel('Statement file')).toBeVisible();
      await expect(page.getByRole('button', { name: 'Upload statement' })).toBeInViewport();
      await fits();
    });
  }

  test('upload validation and inline deletion forms are accessible', async ({ page, browserName }) => {
    const tab = browserName === 'webkit' && process.platform === 'darwin' ? 'Alt+Tab' : 'Tab';
    await page.setViewportSize({ width: 390, height: 844 });
    await login(page, '/settings');
    const card = page.locator('.review-row').filter({ hasText: label });
    const trigger = card.getByRole('button', { name: 'Review card deletion' });
    await trigger.focus();
    await page.keyboard.press('Enter');
    await expect(card.getByRole('button', { name: 'Close deletion' })).toHaveAttribute('aria-expanded', 'true');
    await page.keyboard.press(tab);
    await expect(card.getByLabel('Current password')).toBeFocused();
    await page.keyboard.press(tab);
    await expect(card.getByRole('button', { name: 'Delete card', exact: true })).toBeFocused();
    await page.keyboard.press(tab);
    await expect(card.getByRole('button', { name: 'Cancel' })).toBeFocused();
    await page.keyboard.press('Enter');
    await expect(card.getByLabel('Current password')).toHaveCount(0);
    await expect(trigger).toBeFocused();

    await open(page, '/statements');
    const file = page.getByLabel('Statement file');
    await file.setInputFiles({ name: 'wrong.txt', mimeType: 'text/plain', buffer: Buffer.from('Synthetic fixture') });
    await page.getByRole('button', { name: 'Upload statement' }).click();
    await expect(page.getByRole('alert')).toContainText('supported text PDF');
    expect((await new AxeBuilder({ page }).include('main')
      .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa']).analyze()).violations).toEqual([]);
  });

  test('mobile keyboard moves through menu and restores focus on Escape', async ({ page, browserName }) => {
    const tab = browserName === 'webkit' && process.platform === 'darwin' ? 'Alt+Tab' : 'Tab';
    await page.setViewportSize({ width: 390, height: 844 });
    await login(page);
    const main = page.getByRole('main');
    const toggle = page.getByRole('button', { name: 'Open navigation' });
    await expect(main).toBeFocused();
    await page.keyboard.press('Shift+' + tab);
    await expect(toggle).toBeFocused();
    expect(await toggle.evaluate(button => getComputedStyle(button).outlineStyle)).toBe('solid');
    await page.keyboard.press('Enter');
    const nav = page.getByRole('navigation', { name: 'Mobile navigation' });
    await expect(nav).toBeVisible();
    await page.keyboard.press(tab);
    await expect(nav.getByRole('link').first()).toBeFocused();
    await page.keyboard.press('Escape');
    await expect(nav).toBeHidden();
    await expect(toggle).toBeFocused();
    await page.keyboard.press('Enter');
    await page.keyboard.press(tab);
    await page.keyboard.press('Enter');
    await expect(nav).toBeHidden();
    await expect(toggle).toBeFocused();
  });
});
