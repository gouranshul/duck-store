import { request } from './client';
import type { Duck, DuckChanges, DuckPage, NewDuck, SortDirection } from './types';

export interface ListParams {
  sort: SortDirection;
  page: number;
  size: number;
}

export async function listDucks({ sort, page, size }: ListParams): Promise<DuckPage> {
  const query = new URLSearchParams({ sort: `quantity,${sort}`, page: String(page), size: String(size) });
  return (await request<DuckPage>(`/ducks?${query}`)).data;
}

export async function getDuck(id: number): Promise<Duck> {
  return (await request<Duck>(`/ducks/${id}`)).data;
}

/**
 * Adds ducks. Same color, size and unit price merges into the existing duck (`merged: true`).
 * The idempotency key must be reused for retries of the same add, so a retry never adds twice.
 */
export async function addDuck(duck: NewDuck, idempotencyKey: string): Promise<Duck> {
  return (
    await request<Duck>('/ducks', {
      method: 'POST',
      headers: { 'Idempotency-Key': idempotencyKey },
      body: JSON.stringify(duck),
    })
  ).data;
}

/** Edits price and quantity. Fails with 412 STALE_VERSION if the duck changed since `version`. */
export async function updateDuck(id: number, version: number, changes: DuckChanges): Promise<Duck> {
  return (
    await request<Duck>(`/ducks/${id}`, {
      method: 'PUT',
      headers: { 'If-Match': `"${version}"` },
      body: JSON.stringify(changes),
    })
  ).data;
}

export async function deleteDuck(id: number): Promise<void> {
  await request<void>(`/ducks/${id}`, { method: 'DELETE' });
}
