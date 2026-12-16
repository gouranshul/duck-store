import { http, HttpResponse } from 'msw';
import { setupServer } from 'msw/node';
import type { Duck, Problem } from '../api/types';

/**
 * An in-memory stand-in for the backend that follows the same rules (merge, idempotency keys,
 * versions, logical delete), so component tests exercise realistic behaviour. Individual tests
 * override handlers to simulate failures.
 */
export interface FakeState {
  ducks: (Duck & { deleted: boolean })[];
  nextId: number;
  keys: Map<string, { body: string; status: number; response: Duck }>;
  requests: { method: string; url: string; headers: Record<string, string>; body: unknown }[];
}

export const state: FakeState = { ducks: [], nextId: 1, keys: new Map(), requests: [] };

export function resetFake(ducks: Omit<Duck, 'version'>[] = []) {
  state.ducks = ducks.map((d) => ({ ...d, version: 0, deleted: false }));
  state.nextId = Math.max(0, ...ducks.map((d) => d.id)) + 1;
  state.keys = new Map();
  state.requests = [];
}

export function problem(status: number, code: string, detail: string, errors?: Problem['errors']) {
  return HttpResponse.json({ status, code, detail, title: code, errors, traceId: 'test-trace' } satisfies Problem, {
    status,
    headers: { 'Content-Type': 'application/problem+json' },
  });
}

const visible = (d: Duck & { deleted: boolean }): Duck => {
  const { deleted: _deleted, ...duck } = d;
  return duck;
};

async function record(request: Request) {
  const text = await request.clone().text();
  state.requests.push({
    method: request.method,
    url: request.url,
    headers: Object.fromEntries(request.headers.entries()),
    body: text ? JSON.parse(text) : undefined,
  });
}

const API = 'http://localhost:3000/api/v1';

export const handlers = [
  http.get(`${API}/ducks`, async ({ request }) => {
    await record(request);
    const url = new URL(request.url);
    const desc = (url.searchParams.get('sort') ?? 'quantity,desc') === 'quantity,desc';
    const page = Number(url.searchParams.get('page') ?? 0);
    const size = Number(url.searchParams.get('size') ?? 20);
    const active = state.ducks
      .filter((d) => !d.deleted)
      .sort((a, b) => (desc ? b.quantity - a.quantity : a.quantity - b.quantity) || a.id - b.id);
    return HttpResponse.json({
      items: active.slice(page * size, page * size + size).map(visible),
      page,
      size,
      totalItems: active.length,
      totalPages: Math.ceil(active.length / size),
      sort: desc ? 'quantity,desc' : 'quantity,asc',
    });
  }),

  http.get(`${API}/ducks/:id`, async ({ request, params }) => {
    await record(request);
    const duck = state.ducks.find((d) => d.id === Number(params.id) && !d.deleted);
    return duck ? HttpResponse.json(visible(duck)) : problem(404, 'DUCK_NOT_FOUND', `Duck ${params.id} does not exist`);
  }),

  http.post(`${API}/ducks`, async ({ request }) => {
    await record(request);
    const key = request.headers.get('Idempotency-Key');
    if (!key || !/^[0-9a-f-]{36}$/.test(key)) {
      return problem(400, 'IDEMPOTENCY_KEY_REQUIRED', 'Every add needs an Idempotency-Key');
    }
    const text = await request.text();
    const seen = state.keys.get(key);
    if (seen) {
      return seen.body === text
        ? HttpResponse.json(seen.response, { status: seen.status, headers: { 'Idempotent-Replayed': 'true' } })
        : problem(422, 'IDEMPOTENCY_KEY_REUSED', 'Key used for a different request');
    }
    const body = JSON.parse(text) as Duck;
    const existing = state.ducks.find(
      (d) => !d.deleted && d.color === body.color && d.size === body.size && d.unitPrice === body.unitPrice,
    );
    let response: Duck;
    let status: number;
    if (existing) {
      existing.quantity += body.quantity;
      existing.version += 1;
      response = { ...visible(existing), merged: true };
      status = 200;
    } else {
      const created = { id: state.nextId++, color: body.color, size: body.size, unitPrice: body.unitPrice,
        quantity: body.quantity, version: 0, deleted: false };
      state.ducks.push(created);
      response = { ...visible(created), merged: false };
      status = 201;
    }
    state.keys.set(key, { body: text, status, response });
    return HttpResponse.json(response, { status });
  }),

  http.put(`${API}/ducks/:id`, async ({ request, params }) => {
    await record(request);
    const duck = state.ducks.find((d) => d.id === Number(params.id) && !d.deleted);
    if (!duck) {
      return problem(404, 'DUCK_NOT_FOUND', `Duck ${params.id} does not exist`);
    }
    const ifMatch = request.headers.get('If-Match');
    if (!ifMatch) {
      return problem(428, 'PRECONDITION_REQUIRED', 'Send If-Match');
    }
    if (ifMatch !== `"${duck.version}"`) {
      return problem(412, 'STALE_VERSION', 'Duck was changed');
    }
    const body = (await request.json()) as { unitPrice: number; quantity: number };
    const clash = state.ducks.find(
      (d) => d !== duck && !d.deleted && d.color === duck.color && d.size === duck.size && d.unitPrice === body.unitPrice,
    );
    if (clash) {
      return problem(409, 'DUPLICATE_LOT', 'Another active duck already has this price');
    }
    duck.unitPrice = body.unitPrice;
    duck.quantity = body.quantity;
    duck.version += 1;
    return HttpResponse.json(visible(duck), { headers: { ETag: `"${duck.version}"` } });
  }),

  http.delete(`${API}/ducks/:id`, async ({ request, params }) => {
    await record(request);
    const duck = state.ducks.find((d) => d.id === Number(params.id));
    if (!duck) {
      return problem(404, 'DUCK_NOT_FOUND', `Duck ${params.id} does not exist`);
    }
    duck.deleted = true;
    return new HttpResponse(null, { status: 204 });
  }),
];

export const server = setupServer(...handlers);
