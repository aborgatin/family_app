import { describe, expect, it } from 'vitest';
import { takeUnhandledRequests } from './unhandledRequests';

// The app takes a refused request for a lost connection, so without this a test that forgot a
// handler passed (the #305 retro, #351).

const ask = (path: string, init?: RequestInit) =>
  fetch(new URL(path, window.location.origin), init).catch(() => undefined);

describe('a request without a handler', () => {
  it.fails('fails the test that made it, though the test itself passes', async () => {
    await ask('/api/no-such-thing');
  });

  it.fails('fails it for a picture too', async () => {
    await ask('/api/pictures/1.png');
  });

  it.fails('fails it when nobody waited for the answer', () => {
    void ask('/api/no-such-thing');
  });

  it('is named with its method, address and test', async () => {
    await ask('/api/no-such-thing?of=mine', { method: 'POST', body: '{}' });

    expect(takeUnhandledRequests()).toEqual([
      'POST /api/no-such-thing?of=mine (in "a request without a handler > is named with its method, address and test")',
    ]);
  });

  it('leaves the next test alone', () => {
    expect(takeUnhandledRequests()).toEqual([]);
  });
});
