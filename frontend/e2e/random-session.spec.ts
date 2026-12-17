import { expect, test, type APIRequestContext, type Page } from '@playwright/test';

/**
 * A long random session in a real browser against the real backend: random adds (new and merging),
 * edits (including stale ones), deletes (confirmed and cancelled), invalid input, sorting and paging.
 * After every step the visible table must equal what the API returns for the same sort and page,
 * and the browser must not have logged a single error.
 *
 *   RANDOM_SEED=7 RANDOM_STEPS=80 npm run test:e2e -- random-session
 */
const SEED = Number(process.env.RANDOM_SEED ?? Date.now() % 100_000);
const STEPS = Number(process.env.RANDOM_STEPS ?? 60);
const COLORS = ['Red', 'Green', 'Yellow', 'Black'] as const;
const SIZES = ['XLarge', 'Large', 'Medium', 'Small', 'XSmall'] as const;

function rng(seed: number) {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

interface ApiDuck { id: number; color: string; size: string; unitPrice: number; quantity: number; version: number }

const usd = (n: number) => `${n.toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 })} USD`;

async function visibleState(page: Page) {
  const sort = (await page.getByRole('columnheader', { name: /quantity/i }).getAttribute('aria-sort')) === 'ascending' ? 'asc' : 'desc';
  // One page of ducks renders no pagination bar: read the label only when it is there (never wait for it).
  const pager = page.locator('.pagination span');
  const label = (await pager.count()) > 0 ? await pager.first().textContent() : null;
  const pageIndex = label ? Number(label.match(/Page (\d+)/)![1]) - 1 : 0;
  const rows = await page.locator('tbody tr').evaluateAll((trs) =>
    trs.map((tr) => Array.from(tr.querySelectorAll('td')).slice(0, 5).map((td) => (td as HTMLElement).textContent!.trim())));
  return { sort, pageIndex, rows };
}

async function expectTableMatchesApi(page: Page, api: APIRequestContext, step: string) {
  await expect.poll(async () => {
    const { sort, pageIndex, rows } = await visibleState(page);
    const body = await (await api.get(`/api/v1/ducks?sort=quantity,${sort}&page=${pageIndex}&size=20`)).json();
    const want = (body.items as ApiDuck[]).map((d) => [String(d.id), d.color, d.size, usd(d.unitPrice), d.quantity.toLocaleString('en-US')]);
    return JSON.stringify(rows) === JSON.stringify(want);
  }, { message: `table differs from the API after: ${step}`, timeout: 10_000 }).toBe(true);
}

test(`random UI session (seed ${SEED}, ${STEPS} steps)`, async ({ page, request }) => {
  test.setTimeout(STEPS * 8_000 + 30_000);
  const random = rng(SEED);
  const pick = <T,>(items: readonly T[]) => items[Math.floor(random() * items.length)]!;
  const price = () => (random() < 0.3 ? pick(['1.00', '10.00', '12.00', '2.49']) : (1 + Math.floor(random() * 99_999) / 100).toFixed(2));
  const errors: string[] = [];
  // Chrome logs every HTTP error response itself; 412 and 409 are expected here (stale edits are provoked on purpose).
  const expected = /Failed to load resource: the server responded with a status of (412|409)/;
  page.on('console', (m) => { if (m.type() === 'error' && !expected.test(m.text())) errors.push(m.text()); });
  page.on('pageerror', (e) => errors.push(String(e)));
  const log: string[] = [];

  await page.goto('/');
  await expect(page.getByRole('table')).toBeVisible();

  for (let i = 0; i < STEPS; i++) {
    const roll = random();
    const rowsOnPage = await page.locator('tbody tr').count();
    const rowId = async () => Number(await page.locator('tbody tr').nth(Math.floor(random() * rowsOnPage)).locator('td').first().textContent());
    let step = '';

    if (roll < 0.28) {
      const v = { color: pick(COLORS), size: pick(SIZES), price: price(), qty: String(1 + Math.floor(random() * 5_000)) };
      step = `add ${JSON.stringify(v)}`;
      await page.getByRole('button', { name: 'Add duck' }).first().click();
      const d = page.getByRole('dialog');
      await d.getByLabel('Color').selectOption(v.color);
      await d.getByLabel('Size').selectOption(v.size);
      await d.getByLabel('Unit price (USD)').fill(v.price);
      await d.getByLabel('Quantity to add').fill(v.qty);
      await (random() < 0.2 ? d.getByRole('button', { name: 'Add duck' }).dblclick() : d.getByRole('button', { name: 'Add duck' }).click());
      await expect(d).toBeHidden();
      const text = (await page.getByRole('status').textContent())!;
      expect(text, step).toMatch(/^(Created duck|Added to duck) #\d+/);
      const id = Number(text.match(/#(\d+)/)![1]);
      const saved = (await (await request.get(`/api/v1/ducks/${id}`)).json()) as ApiDuck;
      expect([saved.color, saved.size, saved.unitPrice.toFixed(2)], step).toEqual([v.color, v.size, Number(v.price).toFixed(2)]);
      expect(text, step).toContain(`${saved.quantity.toLocaleString('en-US')} in stock`);
    } else if (roll < 0.45 && rowsOnPage > 0) {
      const id = await rowId();
      const stale = random() < 0.25;
      const newQty = String(Math.floor(random() * 100_000));
      step = `edit #${id}${stale ? ' (stale)' : ''} qty=${newQty}`;
      await page.getByRole('button', { name: `Edit duck ${id}`, exact: true }).click();
      const d = page.getByRole('dialog');
      if (stale) {
        const current = (await (await request.get(`/api/v1/ducks/${id}`)).json()) as ApiDuck;
        // Someone else changes the quantity while the dialog is open (always to a valid value).
        const changed = await request.put(`/api/v1/ducks/${id}`, {
          headers: { 'If-Match': `"${current.version}"` },
          data: { unitPrice: current.unitPrice, quantity: current.quantity === 0 ? 1 : current.quantity - 1 },
        });
        expect(changed.status(), `${step}: the concurrent change itself`).toBe(200);
      }
      await d.getByLabel('Quantity in stock').fill(newQty);
      await d.getByRole('button', { name: 'Save changes' }).click();
      if (stale) {
        await expect(d.getByText(/changed by someone else/), step).toBeVisible();
        await d.getByRole('button', { name: 'Reload the latest values' }).click();
        const latest = (await (await request.get(`/api/v1/ducks/${id}`)).json()) as ApiDuck;
        await expect(d.getByLabel('Quantity in stock'), `${step}: reloaded value`).toHaveValue(String(latest.quantity));
        await d.getByLabel('Quantity in stock').fill(newQty);
        await d.getByRole('button', { name: 'Save changes' }).click();
      }
      // Only the quantity changes, so a price clash is impossible: the save must succeed.
      await expect(d, step).toBeHidden();
      await expect(page.getByRole('status'), step).toContainText(`Saved duck #${id}`);
      expect(((await (await request.get(`/api/v1/ducks/${id}`)).json()) as ApiDuck).quantity, step).toBe(Number(newQty));
    } else if (roll < 0.57 && rowsOnPage > 0) {
      const id = await rowId();
      const confirm = random() < 0.7;
      step = `delete #${id}${confirm ? '' : ' (cancel)'}`;
      await page.getByRole('button', { name: `Delete duck ${id}`, exact: true }).click();
      await page.getByRole('dialog').getByRole('button', { name: confirm ? 'Delete' : 'Cancel' }).click();
      await expect(page.getByRole('dialog')).toBeHidden();
      expect((await request.get(`/api/v1/ducks/${id}`)).status(), step).toBe(confirm ? 404 : 200);
    } else if (roll < 0.65) {
      step = 'invalid add';
      await page.getByRole('button', { name: 'Add duck' }).first().click();
      const d = page.getByRole('dialog');
      await d.getByLabel('Unit price (USD)').fill(pick(['0', '1.234', 'abc', '-5', '100000000']));
      await d.getByLabel('Quantity to add').fill(pick(['0', '1.5', 'x', '1000001']));
      await d.getByRole('button', { name: 'Add duck' }).click();
      await expect(d.locator('.field-error').first(), step).toBeVisible();
      await page.keyboard.press('Escape');
      await expect(d).toBeHidden();
    } else if (roll < 0.78) {
      step = 'toggle sort';
      await page.getByRole('button', { name: /quantity/i }).click();
    } else if (roll < 0.9) {
      const next = page.getByRole('button', { name: 'Next' });
      step = 'next page';
      if (await next.isVisible() && await next.isEnabled()) await next.click();
    } else {
      const prev = page.getByRole('button', { name: 'Previous' });
      step = 'previous page';
      if (await prev.isVisible() && await prev.isEnabled()) await prev.click();
    }

    log.push(step);
    await expectTableMatchesApi(page, request, `${i + 1}. ${step}`);
  }

  expect(errors, `browser errors during: ${log.join(' | ')}`).toEqual([]);
});
