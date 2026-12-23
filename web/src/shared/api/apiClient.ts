import { isTooLong } from '@/shared/text';
import { reportServerReachable } from './serverReachable';

/** Client-side code for a request that never got an answer (offline, server unreachable). */
export const NETWORK_UNAVAILABLE = 'network.unavailable';

/** A field-level failure inside `validation.failed`. */
export interface FieldError {
  field: string;
  code: string;
}

/**
 * Every failed API call, as `{code, params}` (I1). Show it with `errorMessageKey(error.code)`;
 * never display `code` itself (I3).
 */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    readonly params: Readonly<Record<string, unknown>> = {},
  ) {
    super(code);
    this.name = 'ApiError';
  }

  /** The field errors of a `validation.failed` response; empty for any other error. */
  get fieldErrors(): FieldError[] {
    const errors = this.params.errors;
    return Array.isArray(errors) ? errors.filter(isFieldError) : [];
  }
}

/**
 * Refuses `text` over `max` code points before it is sent, with the `too_long` field error the
 * server would answer (`validation.failed`), so the field shows «Слишком длинно» offline too.
 */
export function throwIfTooLong(field: string, text: string, max: number): void {
  if (isTooLong(text, max)) {
    throw new ApiError(400, 'validation.failed', { errors: [{ field, code: 'too_long' }] });
  }
}

/** The `value.invalid` field error the server would answer, to throw before anything is sent. */
export function invalidValue(field: string): ApiError {
  return new ApiError(400, 'validation.failed', { errors: [{ field, code: 'value.invalid' }] });
}

/**
 * Whatever a failed call threw, as an `ApiError`: the error itself when it is one, otherwise an
 * `unknown` error (status 0), which shows the generic message.
 */
export function asApiError(error: unknown): ApiError {
  return error instanceof ApiError ? error : new ApiError(0, 'unknown');
}

function isFieldError(value: unknown): value is FieldError {
  return (
    typeof value === 'object' &&
    value !== null &&
    typeof (value as Record<string, unknown>).field === 'string' &&
    typeof (value as Record<string, unknown>).code === 'string'
  );
}

const CSRF_COOKIE = 'XSRF-TOKEN';
const CSRF_HEADER = 'X-XSRF-TOKEN';

function csrfToken(): string | undefined {
  const prefix = `${CSRF_COOKIE}=`;
  const cookie = document.cookie.split('; ').find((part) => part.startsWith(prefix));
  return cookie === undefined ? undefined : decodeURIComponent(cookie.slice(prefix.length));
}

/**
 * Sends the request and answers the response when it is a success (2xx). A JSON `body` is sent as
 * JSON, a `FormData` as `multipart/form-data`; `accept` is what the answer may be. Every
 * failure is an `ApiError`.
 */
async function send(
  method: string,
  path: string,
  body?: unknown,
  accept = 'application/json',
): Promise<Response> {
  const headers = new Headers({ Accept: accept });
  const form = body instanceof FormData;
  if (body !== undefined && !form) {
    headers.set('Content-Type', 'application/json');
  }
  if (method !== 'GET') {
    const token = csrfToken();
    if (token !== undefined) {
      headers.set(CSRF_HEADER, token);
    }
  }

  let response: Response;
  try {
    response = await fetch(new URL(path, window.location.origin), {
      method,
      headers,
      credentials: 'same-origin',
      body: body === undefined || form ? body : JSON.stringify(body),
    });
  } catch {
    reportServerReachable(false);
    throw new ApiError(0, NETWORK_UNAVAILABLE);
  }
  // Any answer, even an error status, means the server is there.
  reportServerReachable(true);

  if (!response.ok) {
    throw await toApiError(response);
  }
  return response;
}

async function request<T>(method: string, path: string, body?: unknown): Promise<T> {
  const response = await send(method, path, body);
  if (response.status === 204) {
    return undefined as T;
  }
  return (await response.json()) as T;
}

async function toApiError(response: Response): Promise<ApiError> {
  try {
    const body = (await response.json()) as { code?: unknown; params?: unknown };
    if (typeof body.code === 'string') {
      const params =
        typeof body.params === 'object' && body.params !== null
          ? (body.params as Record<string, unknown>)
          : {};
      return new ApiError(response.status, body.code, params);
    }
  } catch {
    // Not JSON (e.g. a proxy error page): fall through to the generic code.
  }
  return new ApiError(response.status, 'unknown');
}

/** Thin fetch wrapper for `/api`: CSRF header on writes, JSON in and out, typed errors. */
export const api = {
  get: <T>(path: string) => request<T>('GET', path),
  post: <T>(path: string, body?: unknown) => request<T>('POST', path, body),
  put: <T>(path: string, body?: unknown) => request<T>('PUT', path, body),
  patch: <T>(path: string, body?: unknown) => request<T>('PATCH', path, body),
  delete: <T>(path: string, body?: unknown) => request<T>('DELETE', path, body),
  /** A `multipart/form-data` POST (a file upload), JSON answer. */
  postForm: <T>(path: string, form: FormData) => request<T>('POST', path, form),
  /** A GET of a file: the whole successful response, to read or keep as it is. */
  file: (path: string) => send('GET', path, undefined, '*/*'),
};
