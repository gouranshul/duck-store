import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { server } from '../test/fakeApi';
import { ApiError, request } from './client';

const API = 'http://localhost:3000/api/v1';

describe('API client', () => {
  it('turns Problem Details into an ApiError with code and field errors', async () => {
    server.use(http.get(`${API}/x`, () => HttpResponse.json(
      { status: 400, code: 'VALIDATION_FAILED', detail: '1 field is invalid', errors: [{ field: 'color', message: 'bad' }], traceId: 't1' },
      { status: 400, headers: { 'Content-Type': 'application/problem+json' } })));

    const error = await request('/x').catch((e: unknown) => e);

    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({ status: 400, code: 'VALIDATION_FAILED', message: '1 field is invalid', traceId: 't1' });
    expect((error as ApiError).fieldErrors).toEqual([{ field: 'color', message: 'bad' }]);
  });

  it('handles an error without a JSON body', async () => {
    server.use(http.get(`${API}/x`, () => new HttpResponse('<html>Bad gateway</html>', { status: 502, headers: { 'Content-Type': 'text/html' } })));
    const error = (await request('/x').catch((e: unknown) => e)) as ApiError;
    expect(error.status).toBe(502);
    expect(error.code).toBe('UNKNOWN');
    expect(error.message).toBe('Request failed with status 502');
  });

  it('handles a broken JSON error body', async () => {
    server.use(http.get(`${API}/x`, () => new HttpResponse('{oops', { status: 500, headers: { 'Content-Type': 'application/json' } })));
    const error = (await request('/x').catch((e: unknown) => e)) as ApiError;
    expect(error.status).toBe(500);
  });

  it('reports a network failure as status 0', async () => {
    server.use(http.get(`${API}/x`, () => HttpResponse.error()));
    const error = (await request('/x').catch((e: unknown) => e)) as ApiError;
    expect(error.status).toBe(0);
    expect(error.code).toBe('NETWORK_ERROR');
  });

  it('returns undefined data for 204', async () => {
    server.use(http.delete(`${API}/x`, () => new HttpResponse(null, { status: 204 })));
    const response = await request('/x', { method: 'DELETE' });
    expect(response.status).toBe(204);
    expect(response.data).toBeUndefined();
  });

  it('sends JSON content type only with a body', async () => {
    let types: (string | null)[] = [];
    server.use(
      http.get(`${API}/x`, ({ request: r }) => { types.push(r.headers.get('Content-Type')); return HttpResponse.json({}); }),
      http.post(`${API}/x`, ({ request: r }) => { types.push(r.headers.get('Content-Type')); return HttpResponse.json({}); }),
    );
    await request('/x');
    await request('/x', { method: 'POST', body: '{}' });
    expect(types).toEqual([null, 'application/json']);
    types = [];
  });
});
