import { test, expect } from '@playwright/test';
import { readFileSync } from 'node:fs';

test('real L2 view, Bayesian assumptions, sweep depth errors and reset work', async ({ page }) => {
  const errors = [];
  page.on('pageerror', error => errors.push(error.message));
  await page.goto('/');
  await expect(page.getByRole('heading', { name: 'Figgie · L2 Lab', exact: true })).toBeVisible();
  await page.getByRole('tab', { name: /數學實驗/ }).click();
  await expect(page.getByText('83467.5000', { exact: true })).toBeVisible();
  await expect(page.getByText('60.00%', { exact: true })).toBeVisible();
  await page.locator('#like-up').fill('0.2');
  await page.locator('#like-up').blur();
  await expect(page.getByText('33.33%', { exact: true })).toBeVisible();
  await page.locator('#quantity').fill('100000');
  await page.locator('#quantity').blur();
  await expect(page.getByRole('alert').filter({ hasText: '超出可見深度' })).toHaveCount(2);
  await page.getByRole('button', { name: '還原真實盤口與教學假設' }).click();
  await expect(page.locator('#quantity')).toHaveValue('0.25');
  await expect(page.getByText('60.00%', { exact: true })).toBeVisible();
  await page.locator('#like-up').fill('0');
  await page.locator('#like-up').blur();
  await page.locator('#like-down').fill('0');
  await page.locator('#like-down').blur();
  await expect(page.getByRole('alert').filter({ hasText: '後驗未定義' })).toBeVisible();
  expect(errors).toEqual([]);
});

test('default tab is the bundled forecast with an eight-horizon summary; uploads and errors are explicit', async ({ page }) => {
  const errors = [];
  page.on('pageerror', error => errors.push(error.message));
  await page.goto('/');
  await expect(page.getByRole('tab', { name: /預測結果/ })).toHaveAttribute('aria-selected', 'true');
  await expect(page.getByText('只計分一次')).toBeVisible();
  await expect(page.getByText('準確率唔等於獲利')).toBeVisible();
  const forecastPath = new URL('../research-results/forecast.json', import.meta.url);
  const forecast = JSON.parse(readFileSync(forecastPath, 'utf8'));
  const summary = page.locator('table').first();
  await expect(summary.locator('tbody tr')).toHaveCount(8);
  await expect(summary.locator('tbody tr').first()).toContainText('54.4% [53.5%, 55.3%]');
  await expect(summary.locator('tbody tr').nth(7)).toContainText(String(forecast.horizons[7].holdout.testN));
  await expect(summary.locator('tbody tr.flag')).not.toHaveCount(0);
  await expect(page.locator('details').filter({ hasText: '7d · ok' })).toHaveCount(1);
  await page.locator('details').filter({ hasText: '5m · ok' }).locator('summary').first().click();
  await expect(page.locator('details[open] tbody tr')).toHaveCount(4);
  await page.getByRole('button', { name: '清除報告' }).click();
  await expect(page.getByText('尚未載入研究結果', { exact: true })).toBeVisible();
  await page.locator('#report-file').setInputFiles(forecastPath.pathname);
  await expect(page.locator('table').first().locator('tbody tr')).toHaveCount(8);
  await page.locator('#report-file').setInputFiles({ name: 'old.json', mimeType: 'application/json', buffer: Buffer.from(JSON.stringify({ formatVersion: 1, dataset: {}, horizons: [] })) });
  await expect(page.getByRole('alert')).toContainText('formatVersion: 1 舊版報告已不支援');
  await page.locator('#report-file').setInputFiles({ name: 'bad.json', mimeType: 'application/json', buffer: Buffer.from('{}') });
  await expect(page.getByRole('alert')).toContainText('未能載入');
  expect(errors).toEqual([]);
});

test('Figgie tab teaches Bayes, conditional expectation and adverse selection on the real book', async ({ page }) => {
  const errors = [];
  page.on('pageerror', error => errors.push(error.message));
  await page.goto('/');
  await page.getByRole('tab', { name: /Figgie 數學/ }).click();
  await expect(page.getByRole('heading', { name: /Figgie 數學/ })).toBeVisible();
  await expect(page.getByRole('heading', { name: /A \/ 貝葉斯更新/ })).toBeVisible();
  await expect(page.getByRole('heading', { name: /B \/ 條件期望/ })).toBeVisible();
  await expect(page.getByRole('heading', { name: /C \/ 逆向選擇/ })).toBeVisible();
  await expect(page.getByText('賣盤較厚').first()).toBeVisible();
  await page.locator('#signal').fill('0');
  await page.locator('#signal').blur();
  await expect(page.getByText('50.00%', { exact: true }).first()).toBeVisible();
  await page.locator('#quantity').fill('100000');
  await page.locator('#quantity').blur();
  await expect(page.getByRole('alert').filter({ hasText: '超出可見深度' })).toHaveCount(1);
  expect(errors).toEqual([]);
});

test('mobile layout and keyboard tabs are usable without horizontal page overflow', async ({ page }) => {
  await page.setViewportSize({ width: 375, height: 812 });
  await page.goto('/');
  const overflow = await page.locator('lob-app').evaluate(element => {
    const shell = element.shadowRoot.querySelector('.shell');
    return shell.scrollWidth > shell.clientWidth;
  });
  expect(overflow).toBe(false);
  await page.getByRole('tab', { name: /預測結果/ }).focus();
  await page.keyboard.press('ArrowRight');
  await expect(page.getByRole('tab', { name: /數學實驗/ })).toBeFocused();
  await expect(page.locator('#bid-size')).toBeVisible();
  await page.keyboard.press('End');
  await expect(page.getByRole('tab', { name: /Figgie 數學/ })).toBeFocused();
  await expect(page.locator('#signal')).toBeVisible();
  const figgieOverflow = await page.locator('lob-app').evaluate(element => {
    const shell = element.shadowRoot.querySelector('.shell');
    return shell.scrollWidth > shell.clientWidth;
  });
  expect(figgieOverflow).toBe(false);
  await page.keyboard.press('ArrowRight');
  await expect(page.getByRole('tab', { name: /預測結果/ })).toBeFocused();
  await expect(page.locator('#report-file')).toBeVisible();
  await page.keyboard.press('ArrowLeft');
  await expect(page.getByRole('tab', { name: /Figgie 數學/ })).toBeFocused();
  await page.keyboard.press('Home');
  await expect(page.getByRole('tab', { name: /預測結果/ })).toBeFocused();
});
