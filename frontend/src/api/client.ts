import type { FieldError, Problem } from './types';

/** An API failure: the Problem Details the server sent, or a network failure (status 0). */
export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly fieldErrors: FieldError[];
  readonly traceId: string | undefined;

  constructor(problem: Problem) {
    super(problem.detail ?? problem.title ?? `Request failed with status ${problem.status}`);
    this.name = 'ApiError';
    this.status = problem.status;
    this.code = problem.code ?? 'UNKNOWN';
    this.fieldErrors = problem.errors ?? [];
    this.traceId = problem.traceId;
  }

  static network(): ApiError {
    return new ApiError({
      status: 0,
      code: 'NETWORK_ERROR',
      detail: 'The server could not be reached. Check that the backend is running and try again.',
    });
  }
}

export interface ApiResponse<T> {
  data: T;
  status: number;
  headers: Headers;
}

const BASE = '/api/v1';

async function readProblem(response: Response): Promise<Problem> {
  const fallback: Problem = { status: response.status, detail: `Request failed with status ${response.status}` };
  const type = response.headers.get('Content-Type') ?? '';
  if (!type.includes('json')) {
    return fallback;
  }
  try {
    const body = (await response.json()) as Partial<Problem>;
    return { ...fallback, ...body, status: response.status };
  } catch {
    return fallback;
  }
}

/** Sends a JSON request and returns the parsed body, or throws an {@link ApiError}. */
export async function request<T>(path: string, init: RequestInit = {}): Promise<ApiResponse<T>> {
  const headers = new Headers(init.headers);
  headers.set('Accept', 'application/json');
  if (init.body !== undefined) {
    headers.set('Content-Type', 'application/json');
  }
  let response: Response;
  try {
    // Resolved against the page's origin: same origin in the browser, and an absolute URL in tests.
    response = await fetch(new URL(BASE + path, window.location.origin), { ...init, headers });
  } catch {
    throw ApiError.network();
  }
  if (!response.ok) {
    throw new ApiError(await readProblem(response));
  }
  const text = response.status === 204 ? '' : await response.text();
  const data = (text ? JSON.parse(text) : undefined) as T;
  return { data, status: response.status, headers: response.headers };
}
