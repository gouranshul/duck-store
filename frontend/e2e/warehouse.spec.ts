import { expect, test, type APIRequestContext, type Page } from '@playwright/test';
import { randomUUID } from 'node:crypto';

/**
 * Each test works on its own Black XSmall lot with a unique price, so tests never collide with
 * each other or with demo data, and the real database can be shared.
 */
function uniquePrice(): string {
  return (7000 + Math.floor(Math.random() * 2_000_000) / 100).toFixed(2);
}

const formatted = (price: string) => `${Number(price).toLocaleString('en-US', { minimumFractionDigits: 2 })} USD`;

/** Ducks made by the current test; deleted afterwards so runs never pile up in the listing. */
const created = new Set<number>();

test.afterEach(async ({ request }) => {
  for (const id of created) {
    await request.delete(`/api/v1/ducks/${id}`);
  }
  created.clear();
});

async function idFromStatus(page: Page): Promise<number> {
  const id = Number((await page.getByRole('status').textContent())!.match(/#(\d+)/)![1]);
  created.add(id);
  return id;
}

async function apiAdd(api: APIRequestContext, price: string, quantity: number) {
  const response = await api.post('/api/v1/ducks', {
    headers: { 'Idempotency-Key': randomUUID() },
    data: { color: 'Black', size: 'XSmall', unitPrice: Number(price), quantity },
  });
  expect(response.ok()).toBeTruthy();
  const duck = (await response.json()) as { id: number; quantity: number; version: number };
  created.add(duck.id);
  return duck;
}

async function apiGet(api: APIRequestContext, id: number) {
  return api.get(`/api/v1/ducks/${id}`);
}

/**
 * Opens the warehouse on the page that lists this duck (default sort), whatever else is in the
 * database, so the suite also runs against a well-used warehouse.
 */
async function showDuck(page: Page, api: APIRequestContext, id: number) {
  let index = -1;
  for (let p = 0; index < 0; p++) {
    const body = await (await api.get(`/api/v1/ducks?sort=quantity,desc&size=100&page=${p}`)).json();
    const at = (body.items as { id: number }[]).findIndex((d) => d.id === id);
    if (at >= 0) index = p * 100 + at;
    else if (p + 1 >= body.totalPages) throw new Error(`duck ${id} is not listed`);
  }
  const target = Math.floor(index / 20);
  await page.goto('/');
  await expect(page.getByRole('table')).toBeVisible();
  for (let p = 0; p < target; p++) {
    await page.getByRole('button', { name: 'Next' }).click();
    await expect(page.locator('.pagination span')).toContainText(`Page ${p + 2} of`);
  }
  await expect(page.getByRole('button', { name: `Edit duck ${id}`, exact: true })).toBeVisible();
}

function rowFor(page: Page, id: number) {
  return page.getByRole('row').filter({ has: page.getByRole('cell', { name: String(id), exact: true }) }).first();
}

/** Shows the row for a duck with very high quantity at the top of the default (descending) list. */
const BIG = 1_000_000;

test('adds a new duck, then merges a second add of the same lot', async ({ page, request }) => {
  const price = uniquePrice();
  await page.goto('/');

  for (const qty of ['999999', '1']) {
    await page.getByRole('button', { name: 'Add duck' }).click();
    const dialog = page.getByRole('dialog');
    await dialog.getByLabel('Color').selectOption('Black');
    await dialog.getByLabel('Size').selectOption('XSmall');
    await dialog.getByLabel('Unit price (USD)').fill(price);
    await dialog.getByLabel('Quantity to add').fill(qty);
    await dialog.getByRole('button', { name: 'Add duck' }).click();
    await expect(dialog).toBeHidden();
  }

  await expect(page.getByRole('status')).toContainText(`now 1,000,000 in stock`);
  const id = await idFromStatus(page);
  await showDuck(page, request, id);
  await expect(rowFor(page, id)).toContainText(formatted(price));
  await expect(rowFor(page, id)).toContainText('1,000,000');
  expect((await (await apiGet(request, id)).json()).quantity).toBe(BIG);
});

test('a double click on Add duck adds the ducks once', async ({ page, request }) => {
  const price = uniquePrice();
  await page.goto('/');
  await page.getByRole('button', { name: 'Add duck' }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Color').selectOption('Black');
  await dialog.getByLabel('Size').selectOption('XSmall');
  await dialog.getByLabel('Unit price (USD)').fill(price);
  await dialog.getByLabel('Quantity to add').fill(String(BIG));

  await dialog.getByRole('button', { name: 'Add duck' }).dblclick();

  await expect(page.getByRole('status')).toContainText('Created duck');
  const id = await idFromStatus(page);
  expect((await (await apiGet(request, id)).json()).quantity).toBe(BIG);
});

test('edits price and quantity; the change survives a reload', async ({ page, request }) => {
  const duck = await apiAdd(request, uniquePrice(), BIG);
  const newPrice = uniquePrice();
  await showDuck(page, request, duck.id);

  await page.getByRole('button', { name: `Edit duck ${duck.id}` }).click();
  const dialog = page.getByRole('dialog');
  await expect(dialog.getByLabel('Color')).toHaveValue('Black');
  await expect(dialog.getByLabel('Color')).toHaveAttribute('readonly', '');
  await dialog.getByLabel('Unit price (USD)').fill(newPrice);
  await dialog.getByLabel('Quantity in stock').fill(String(BIG - 1));
  await dialog.getByRole('button', { name: 'Save changes' }).click();
  await expect(page.getByRole('status')).toContainText(`Saved duck #${duck.id}`);

  await showDuck(page, request, duck.id);
  await expect(rowFor(page, duck.id)).toContainText(formatted(newPrice));
  await expect(rowFor(page, duck.id)).toContainText('999,999');
});

test('an edit after someone else changed the duck asks to reload, then saves', async ({ page, request }) => {
  const price = uniquePrice();
  const duck = await apiAdd(request, price, BIG);
  await showDuck(page, request, duck.id);
  await page.getByRole('button', { name: `Edit duck ${duck.id}` }).click();
  const dialog = page.getByRole('dialog');

  await apiAdd(request, price, 5); // someone else merges 5 more ducks meanwhile

  await dialog.getByLabel('Quantity in stock').fill('1');
  await dialog.getByRole('button', { name: 'Save changes' }).click();
  await expect(dialog.getByText(/changed by someone else/)).toBeVisible();
  expect((await (await apiGet(request, duck.id)).json()).quantity).toBe(BIG + 5);

  await dialog.getByRole('button', { name: 'Reload the latest values' }).click();
  await expect(dialog.getByLabel('Quantity in stock')).toHaveValue(String(BIG + 5));
  await dialog.getByLabel('Quantity in stock').fill(String(BIG + 1));
  await dialog.getByRole('button', { name: 'Save changes' }).click();
  await expect(page.getByRole('status')).toContainText(`Saved duck #${duck.id}`);
  expect((await (await apiGet(request, duck.id)).json()).quantity).toBe(BIG + 1);
});

test('changing a price to one another lot already has is refused on the price field', async ({ page, request }) => {
  const taken = uniquePrice();
  await apiAdd(request, taken, BIG);
  const duck = await apiAdd(request, uniquePrice(), BIG);
  await showDuck(page, request, duck.id);

  await page.getByRole('button', { name: `Edit duck ${duck.id}` }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Unit price (USD)').fill(taken);
  await dialog.getByRole('button', { name: 'Save changes' }).click();

  await expect(dialog.getByText(/already has this price/)).toBeVisible();
});

test('deletes only after confirmation, and the duck never comes back', async ({ page, request }) => {
  const duck = await apiAdd(request, uniquePrice(), BIG);
  await showDuck(page, request, duck.id);

  await page.getByRole('button', { name: `Delete duck ${duck.id}` }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Cancel' }).click();
  expect((await apiGet(request, duck.id)).status()).toBe(200);

  await page.getByRole('button', { name: `Delete duck ${duck.id}` }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Delete' }).click();
  await expect(page.getByRole('status')).toContainText(`Deleted duck #${duck.id}`);
  await expect(page.getByRole('button', { name: `Delete duck ${duck.id}` })).toHaveCount(0);

  await page.reload();
  await expect(page.getByRole('table')).toBeVisible();
  await expect(page.getByRole('button', { name: `Delete duck ${duck.id}` })).toHaveCount(0);
  expect((await apiGet(request, duck.id)).status()).toBe(404);
});

test('the quantity header sorts both ways', async ({ page }) => {
  await page.goto('/');
  await expect(page.getByRole('table')).toBeVisible();
  const quantities = async () =>
    (await page.locator('tbody tr td:nth-child(5)').allTextContents()).map((t) => Number(t.replace(/,/g, '')));

  const desc = await quantities();
  expect(desc).toEqual([...desc].sort((a, b) => b - a));

  await page.getByRole('button', { name: /quantity/i }).click();
  await expect(page.getByRole('columnheader', { name: /quantity/i })).toHaveAttribute('aria-sort', 'ascending');
  await expect.poll(async () => {
    const asc = await quantities();
    return asc.length > 0 && asc.every((q, i) => i === 0 || asc[i - 1]! <= q);
  }).toBe(true);
});

test('invalid input is caught in the form and nothing is sent', async ({ page }) => {
  await page.goto('/');
  await page.getByRole('button', { name: 'Add duck' }).click();
  const dialog = page.getByRole('dialog');
  let posted = false;
  page.on('request', (r) => { if (r.method() === 'POST') posted = true; });

  await dialog.getByLabel('Unit price (USD)').fill('10.005');
  await dialog.getByLabel('Quantity to add').fill('0');
  await dialog.getByRole('button', { name: 'Add duck' }).click();

  await expect(dialog.getByText('Choose a color')).toBeVisible();
  await expect(dialog.getByText('Use a number with at most 2 decimals, for example 12.50')).toBeVisible();
  await expect(dialog.getByText('Must be from 1 to 1,000,000')).toBeVisible();
  expect(posted).toBe(false);
});
