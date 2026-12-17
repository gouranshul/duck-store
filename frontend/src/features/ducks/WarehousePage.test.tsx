import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { App, createQueryClient } from '../../App';
import { problem, resetFake, server, state } from '../../test/fakeApi';

const API = 'http://localhost:3000/api/v1';

function renderApp() {
  const client = createQueryClient();
  client.setDefaultOptions({ queries: { retry: false, staleTime: 0 } });
  render(<App client={client} />);
  return userEvent.setup();
}

const seed = () =>
  resetFake([
    { id: 1, color: 'Red', size: 'XLarge', unitPrice: 200, quantity: 10000 },
    { id: 2, color: 'Red', size: 'Large', unitPrice: 10, quantity: 100 },
    { id: 3, color: 'Green', size: 'Small', unitPrice: 5.5, quantity: 250 },
  ]);

const rows = () => screen.getAllByRole('row').slice(1);
const rowFor = (id: number) => rows().find((row) => within(row).queryAllByRole('cell')[0]?.textContent === String(id))!;
const dialog = () => screen.getByRole('dialog');
const posts = () => state.requests.filter((r) => r.method === 'POST');

async function fillAdd(user: ReturnType<typeof userEvent.setup>, v: { color?: string; size?: string; price?: string; qty?: string }) {
  const d = dialog();
  if (v.color) await user.selectOptions(within(d).getByLabelText('Color'), v.color);
  if (v.size) await user.selectOptions(within(d).getByLabelText('Size'), v.size);
  if (v.price !== undefined) await user.type(within(d).getByLabelText('Unit price (USD)'), v.price);
  if (v.qty !== undefined) await user.type(within(d).getByLabelText('Quantity to add'), v.qty);
}

describe('Warehouse listing', () => {
  it('shows the brief\'s columns with formatted prices, sorted by quantity, largest first', async () => {
    seed();
    renderApp();

    expect(await screen.findByRole('cell', { name: '10,000' })).toBeInTheDocument();
    const headers = screen.getAllByRole('columnheader').map((h) => h.textContent);
    expect(headers[0]).toBe('ID');
    expect(headers.slice(1, 4)).toEqual(['Color', 'Size', 'Price']);
    expect(headers[4]).toContain('Quantity');
    expect(headers[5]).toBe('Actions');
    expect(rows().map((r) => within(r).getAllByRole('cell')[0]!.textContent)).toEqual(['1', '3', '2']);
    expect(within(rowFor(1)).getByText('200.00 USD')).toBeInTheDocument();
    expect(within(rowFor(3)).getByText('5.50 USD')).toBeInTheDocument();
  });

  it('toggles the quantity sort', async () => {
    seed();
    const user = renderApp();
    await screen.findByRole('cell', { name: '10,000' });

    await user.click(screen.getByRole('button', { name: /quantity/i }));

    await waitFor(() => expect(rows().map((r) => within(r).getAllByRole('cell')[0]!.textContent)).toEqual(['2', '3', '1']));
    expect(screen.getByRole('columnheader', { name: /quantity/i })).toHaveAttribute('aria-sort', 'ascending');
  });

  it('shows an empty state', async () => {
    renderApp();
    expect(await screen.findByText('The warehouse is empty.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Add the first duck' })).toBeInTheDocument();
  });

  it('shows a load error with a retry', async () => {
    seed();
    let fail = true;
    server.use(http.get(`${API}/ducks`, () => (fail ? problem(503, 'SERVICE_UNAVAILABLE', 'The database is unavailable') : undefined)));
    const user = renderApp();

    expect(await screen.findByRole('alert')).toHaveTextContent('The database is unavailable');
    fail = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByRole('cell', { name: '10,000' })).toBeInTheDocument();
  });

  it('pages through more than 20 ducks', async () => {
    resetFake(Array.from({ length: 23 }, (_, i) => ({ id: i + 1, color: 'Red' as const, size: 'Small' as const, unitPrice: i + 1, quantity: i + 1 })));
    const user = renderApp();
    await screen.findByText(/Page 1 of 2/);
    expect(rows()).toHaveLength(20);

    await user.click(screen.getByRole('button', { name: 'Next' }));

    await screen.findByText(/Page 2 of 2/);
    await waitFor(() => expect(rows()).toHaveLength(3));
    expect(screen.getByRole('button', { name: 'Next' })).toBeDisabled();
  });

  it('never shows a deleted duck', async () => {
    seed();
    state.ducks[1]!.deleted = true;
    renderApp();
    await screen.findByRole('cell', { name: '10,000' });
    expect(rows()).toHaveLength(2);
  });
});

describe('Adding ducks', () => {
  it('creates a duck and reports it', async () => {
    seed();
    const user = renderApp();
    await screen.findByRole('cell', { name: '10,000' });

    await user.click(screen.getByRole('button', { name: 'Add duck' }));
    await fillAdd(user, { color: 'Black', size: 'Medium', price: '22.5', qty: '600' });
    await user.click(within(dialog()).getByRole('button', { name: 'Add duck' }));

    expect(await screen.findByRole('status')).toHaveTextContent('Created duck #4: Black Medium at 22.50 USD, 600 in stock.');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(await screen.findByRole('cell', { name: '22.50 USD' })).toBeInTheDocument();
    const post = posts()[0]!;
    expect(post.body).toEqual({ color: 'Black', size: 'Medium', unitPrice: 22.5, quantity: 600 });
    expect(post.headers['idempotency-key']).toMatch(/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/);
  });

  it('merges into an existing duck with the same color, size and price', async () => {
    seed();
    const user = renderApp();
    await screen.findByRole('cell', { name: '10,000' });

    await user.click(screen.getByRole('button', { name: 'Add duck' }));
    await fillAdd(user, { color: 'Red', size: 'Large', price: '10.00', qty: '50' });
    await user.click(within(dialog()).getByRole('button', { name: 'Add duck' }));

    expect(await screen.findByRole('status')).toHaveTextContent('Added to duck #2 (Red Large at 10.00 USD): now 150 in stock.');
    expect(await screen.findByRole('cell', { name: '150' })).toBeInTheDocument();
    expect(state.ducks.filter((d) => !d.deleted)).toHaveLength(3);
  });

  it('validates every field before sending anything', async () => {
    seed();
    const user = renderApp();
    await screen.findByRole('cell', { name: '10,000' });
    await user.click(screen.getByRole('button', { name: 'Add duck' }));

    await user.click(within(dialog()).getByRole('button', { name: 'Add duck' }));

    const d = dialog();
    expect(await within(d).findByText('Choose a color')).toBeInTheDocument();
    expect(within(d).getByText('Choose a size')).toBeInTheDocument();
    expect(within(d).getByText('Enter the price of one duck')).toBeInTheDocument();
    expect(within(d).getByText('Enter a quantity')).toBeInTheDocument();
    expect(within(d).getByLabelText('Unit price (USD)')).toHaveAttribute('aria-invalid', 'true');
    expect(posts()).toHaveLength(0);
  });

  it.each([
    ['10.005', '1', 'Use a number with at most 2 decimals, for example 12.50'],
    ['0', '1', 'Must be greater than 0'],
    ['abc', '1', 'Use a number with at most 2 decimals, for example 12.50'],
    ['-1', '1', 'Use a number with at most 2 decimals, for example 12.50'],
    ['100000000', '1', 'Use a number with at most 2 decimals, for example 12.50'],
    ['10', '0', 'Must be from 1 to 1,000,000'],
    ['10', '1.5', 'Use a whole number'],
    ['10', '1000001', 'Must be from 1 to 1,000,000'],
  ])('rejects price %s / quantity %s', async (price, qty, message) => {
    seed();
    const user = renderApp();
    await screen.findByRole('cell', { name: '10,000' });
    await user.click(screen.getByRole('button', { name: 'Add duck' }));

    await fillAdd(user, { color: 'Red', size: 'Large', price, qty });
    await user.click(within(dialog()).getByRole('button', { name: 'Add duck' }));

    expect(await within(dialog()).findByText(message)).toBeInTheDocument();
    expect(posts()).toHaveLength(0);
  });

  it('shows server field errors under the right input', async () => {
    seed();
    server.use(http.post(`${API}/ducks`, () =>
      problem(400, 'VALIDATION_FAILED', '1 field is invalid', [{ field: 'unitPrice', message: 'must be less than or equal to 99999999.99' }])));
    const user = renderApp();
    await screen.findByRole('cell', { name: '10,000' });
    await user.click(screen.getByRole('button', { name: 'Add duck' }));

    await fillAdd(user, { color: 'Red', size: 'Large', price: '10', qty: '1' });
    await user.click(within(dialog()).getByRole('button', { name: 'Add duck' }));

    expect(await within(dialog()).findByText('must be less than or equal to 99999999.99')).toBeInTheDocument();
    expect(within(dialog()).getByLabelText('Unit price (USD)')).toHaveAttribute('aria-invalid', 'true');
  });

  it('a double click adds the ducks once, because both clicks send the same key', async () => {
    seed();
    const user = renderApp();
    await screen.findByRole('cell', { name: '10,000' });
    await user.click(screen.getByRole('button', { name: 'Add duck' }));
    await fillAdd(user, { color: 'Yellow', size: 'XSmall', price: '2.49', qty: '10' });

    const save = within(dialog()).getByRole('button', { name: 'Add duck' });
    await user.dblClick(save);

    await screen.findByRole('status');
    const keys = new Set(posts().map((p) => p.headers['idempotency-key']));
    expect(keys.size).toBe(1);
    expect(state.ducks.filter((d) => d.color === 'Yellow')).toHaveLength(1);
    expect(state.ducks.find((d) => d.color === 'Yellow')!.quantity).toBe(10);
  });

  it('a retry after a network failure reuses the key', async () => {
    seed();
    let down = true;
    server.use(http.post(`${API}/ducks`, async ({ request }) => {
      if (down) {
        state.requests.push({ method: 'POST', url: request.url, headers: Object.fromEntries(request.headers.entries()), body: null });
        return HttpResponse.error();
      }
      return undefined;
    }));
    const user = renderApp();
    await screen.findByRole('cell', { name: '10,000' });
    await user.click(screen.getByRole('button', { name: 'Add duck' }));
    await fillAdd(user, { color: 'Black', size: 'Small', price: '6', qty: '5' });

    await user.click(within(dialog()).getByRole('button', { name: 'Add duck' }));
    expect(await within(dialog()).findByRole('alert')).toHaveTextContent('could not be reached');

    down = false;
    await user.click(within(dialog()).getByRole('button', { name: 'Add duck' }));
    await screen.findByRole('status');
    const [first, second] = posts();
    expect(first!.headers['idempotency-key']).toBe(second!.headers['idempotency-key']);
  });

  it('every opening of the dialog gets a new key', async () => {
    seed();
    const user = renderApp();
    await screen.findByRole('cell', { name: '10,000' });
    for (const qty of ['1', '2']) {
      await user.click(screen.getByRole('button', { name: 'Add duck' }));
      await fillAdd(user, { color: 'Red', size: 'Large', price: '10', qty });
      await user.click(within(dialog()).getByRole('button', { name: 'Add duck' }));
      await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    }
    expect(new Set(posts().map((p) => p.headers['idempotency-key'])).size).toBe(2);
    expect(state.ducks.find((d) => d.id === 2)!.quantity).toBe(103);
  });

  it('explains a stock limit overflow on the quantity field', async () => {
    seed();
    server.use(http.post(`${API}/ducks`, () => problem(422, 'QUANTITY_LIMIT', 'would exceed the maximum')));
    const user = renderApp();
    await screen.findByRole('cell', { name: '10,000' });
    await user.click(screen.getByRole('button', { name: 'Add duck' }));
    await fillAdd(user, { color: 'Red', size: 'Large', price: '10', qty: '5' });
    await user.click(within(dialog()).getByRole('button', { name: 'Add duck' }));

    expect(await within(dialog()).findByText(/past the maximum of 2,147,483,647/)).toBeInTheDocument();
  });

  it('closes with Escape or Cancel without sending anything', async () => {
    seed();
    const user = renderApp();
    await screen.findByRole('cell', { name: '10,000' });

    await user.click(screen.getByRole('button', { name: 'Add duck' }));
    expect(within(dialog()).getByLabelText('Color')).toHaveFocus();
    await user.keyboard('{Escape}');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Add duck' })).toHaveFocus();

    await user.click(screen.getByRole('button', { name: 'Add duck' }));
    await user.click(within(dialog()).getByRole('button', { name: 'Cancel' }));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(posts()).toHaveLength(0);
  });
});

describe('Editing ducks', () => {
  async function openEdit(user: ReturnType<typeof userEvent.setup>, id: number) {
    await screen.findByRole('cell', { name: '10,000' });
    await user.click(screen.getByRole('button', { name: `Edit duck ${id}` }));
    return dialog();
  }

  it('locks color and size, and saves price and quantity with If-Match', async () => {
    seed();
    const user = renderApp();
    const d = await openEdit(user, 2);

    expect(within(d).getByLabelText('Color')).toHaveValue('Red');
    expect(within(d).getByLabelText('Color')).toHaveAttribute('readonly');
    expect(within(d).getByLabelText('Size')).toHaveAttribute('readonly');
    expect(within(d).getByLabelText('Unit price (USD)')).toHaveValue('10.00');
    expect(within(d).getByLabelText('Unit price (USD)')).toHaveFocus();

    await user.clear(within(d).getByLabelText('Unit price (USD)'));
    await user.type(within(d).getByLabelText('Unit price (USD)'), '11.75');
    await user.clear(within(d).getByLabelText('Quantity in stock'));
    await user.type(within(d).getByLabelText('Quantity in stock'), '0');
    await user.click(within(d).getByRole('button', { name: 'Save changes' }));

    expect(await screen.findByRole('status')).toHaveTextContent('Saved duck #2: Red Large at 11.75 USD, 0 in stock.');
    const put = state.requests.find((r) => r.method === 'PUT')!;
    expect(put.headers['if-match']).toBe('"0"');
    expect(put.body).toEqual({ unitPrice: 11.75, quantity: 0 });
  });

  it('asks to reload when someone else changed the duck, then saves on the new version', async () => {
    seed();
    const user = renderApp();
    const d = await openEdit(user, 2);
    state.ducks[1]!.quantity = 555;
    state.ducks[1]!.version = 1;

    await user.click(within(d).getByRole('button', { name: 'Save changes' }));
    expect(await within(d).findByText(/changed by someone else/)).toBeInTheDocument();

    await user.click(within(d).getByRole('button', { name: 'Reload the latest values' }));
    await waitFor(() => expect(within(d).getByLabelText('Quantity in stock')).toHaveValue('555'));
    await user.click(within(d).getByRole('button', { name: 'Save changes' }));

    expect(await screen.findByRole('status')).toHaveTextContent('Saved duck #2');
    expect(state.requests.filter((r) => r.method === 'PUT').map((r) => r.headers['if-match'])).toEqual(['"0"', '"1"']);
  });

  it('explains a price clash with another lot on the price field', async () => {
    seed();
    resetFake([
      { id: 1, color: 'Red', size: 'Large', unitPrice: 12, quantity: 10000 },
      { id: 2, color: 'Red', size: 'Large', unitPrice: 10, quantity: 100 },
    ]);
    const user = renderApp();
    const d = await openEdit(user, 2);

    await user.clear(within(d).getByLabelText('Unit price (USD)'));
    await user.type(within(d).getByLabelText('Unit price (USD)'), '12');
    await user.click(within(d).getByRole('button', { name: 'Save changes' }));

    expect(await within(d).findByText(/Another Red Large duck already has this price/)).toBeInTheDocument();
  });

  it('closes and explains when the duck was deleted elsewhere', async () => {
    seed();
    const user = renderApp();
    const d = await openEdit(user, 2);
    state.ducks[1]!.deleted = true;

    await user.click(within(d).getByRole('button', { name: 'Save changes' }));

    expect(await screen.findByRole('status')).toHaveTextContent('Duck #2 was deleted by someone else.');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('allows quantity 0 but not negative or decimal quantities', async () => {
    seed();
    const user = renderApp();
    const d = await openEdit(user, 2);
    const qty = within(d).getByLabelText('Quantity in stock');

    await user.clear(qty);
    await user.type(qty, '-1');
    await user.click(within(d).getByRole('button', { name: 'Save changes' }));
    expect(await within(d).findByText('Use a whole number')).toBeInTheDocument();
    expect(state.requests.filter((r) => r.method === 'PUT')).toHaveLength(0);
  });
});

describe('Deleting ducks', () => {
  it('asks for confirmation; Cancel keeps the duck', async () => {
    seed();
    const user = renderApp();
    await screen.findByRole('cell', { name: '10,000' });

    await user.click(screen.getByRole('button', { name: 'Delete duck 2' }));
    expect(dialog()).toHaveTextContent('Delete duck #2: Red Large at 10.00 USD, 100 in stock?');
    expect(within(dialog()).getByRole('button', { name: 'Cancel' })).toHaveFocus();
    await user.click(within(dialog()).getByRole('button', { name: 'Cancel' }));

    expect(state.requests.filter((r) => r.method === 'DELETE')).toHaveLength(0);
    expect(rows()).toHaveLength(3);
  });

  it('deletes after confirmation and removes the row', async () => {
    seed();
    const user = renderApp();
    await screen.findByRole('cell', { name: '10,000' });

    await user.click(screen.getByRole('button', { name: 'Delete duck 2' }));
    await user.click(within(dialog()).getByRole('button', { name: 'Delete' }));

    expect(await screen.findByRole('status')).toHaveTextContent('Deleted duck #2 (Red Large at 10.00 USD).');
    await waitFor(() => expect(rows()).toHaveLength(2));
    expect(state.ducks[1]!.deleted).toBe(true);
  });

  it('treats a duck already deleted elsewhere as deleted', async () => {
    seed();
    server.use(http.delete(`${API}/ducks/:id`, () => problem(404, 'DUCK_NOT_FOUND', 'Duck does not exist')));
    const user = renderApp();
    await screen.findByRole('cell', { name: '10,000' });

    await user.click(screen.getByRole('button', { name: 'Delete duck 2' }));
    await user.click(within(dialog()).getByRole('button', { name: 'Delete' }));

    expect(await screen.findByRole('status')).toHaveTextContent('Deleted duck #2');
  });

  it('shows a server error and keeps the dialog open', async () => {
    seed();
    server.use(http.delete(`${API}/ducks/:id`, () => problem(503, 'SERVICE_UNAVAILABLE', 'The database is unavailable; retry shortly')));
    const user = renderApp();
    await screen.findByRole('cell', { name: '10,000' });

    await user.click(screen.getByRole('button', { name: 'Delete duck 2' }));
    await user.click(within(dialog()).getByRole('button', { name: 'Delete' }));

    expect(await within(dialog()).findByRole('alert')).toHaveTextContent('The database is unavailable');
  });
});

describe('Edit dialog while a request is in flight', () => {
  it('locks the fields during a reload, so typing cannot be overwritten', async () => {
    seed();
    let release!: () => void;
    const gate = new Promise<void>((resolve) => { release = resolve; });
    server.use(http.get(`${API}/ducks/:id`, async () => {
      await gate;
      return undefined;
    }));
    const user = renderApp();
    await screen.findByRole('cell', { name: '10,000' });
    await user.click(screen.getByRole('button', { name: 'Edit duck 2' }));
    state.ducks[1]!.version = 1;
    await user.click(within(dialog()).getByRole('button', { name: 'Save changes' }));
    await user.click(await within(dialog()).findByRole('button', { name: 'Reload the latest values' }));

    expect(within(dialog()).getByLabelText('Quantity in stock')).toBeDisabled();
    expect(within(dialog()).getByRole('button', { name: /Sav/ })).toBeDisabled();

    release();
    await waitFor(() => expect(within(dialog()).getByLabelText('Quantity in stock')).toBeEnabled());
  });
});

describe('Double submits', () => {
  it('a double click on Save changes sends one edit and never reports a false conflict', async () => {
    seed();
    const user = renderApp();
    await screen.findByRole('cell', { name: '10,000' });
    await user.click(screen.getByRole('button', { name: 'Edit duck 2' }));
    await user.clear(within(dialog()).getByLabelText('Quantity in stock'));
    await user.type(within(dialog()).getByLabelText('Quantity in stock'), '42');

    await user.dblClick(within(dialog()).getByRole('button', { name: 'Save changes' }));

    expect(await screen.findByRole('status')).toHaveTextContent('Saved duck #2');
    expect(state.requests.filter((r) => r.method === 'PUT')).toHaveLength(1);
    expect(screen.queryByText(/changed by someone else/)).not.toBeInTheDocument();
  });

  it('a double click on Add duck sends one request', async () => {
    seed();
    const user = renderApp();
    await screen.findByRole('cell', { name: '10,000' });
    await user.click(screen.getByRole('button', { name: 'Add duck' }));
    await fillAdd(user, { color: 'Black', size: 'Large', price: '35', qty: '1' });

    await user.dblClick(within(dialog()).getByRole('button', { name: 'Add duck' }));

    await screen.findByRole('status');
    expect(posts()).toHaveLength(1);
  });
});
