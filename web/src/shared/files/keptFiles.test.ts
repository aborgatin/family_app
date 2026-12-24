import { afterEach, describe, expect, it, vi } from 'vitest';
import { fakeCaches } from '@/test/cacheStorage';
import { COVER_CACHE } from '@/test/covers';
import { clearKeptFiles, openedDocuments, recipeCovers } from '@/shared/files';

// Files kept on the device (ADR-0016): what the screens can't show happening. The rest is in
// features/medical/documents.test.tsx and features/recipes/covers.test.tsx.

const URL_OF_COVER = 'http://localhost:3000/api/recipes/covers/1';

afterEach(() => {
  vi.restoreAllMocks();
});

describe('Files kept on the device', () => {
  it('all go when cleared, with one whose download ends only afterwards', async () => {
    await openedDocuments.keep('/api/documents/1/file', new Response('анализ'));
    await recipeCovers.keep(URL_OF_COVER, new Response('борщ'));
    let end: (response: Response) => void = () => {};
    const fetching = recipeCovers.fetch(
      URL_OF_COVER,
      () =>
        new Promise((resolve) => {
          end = resolve;
        }),
    );

    await clearKeptFiles();
    expect(fakeCaches.cacheNames()).toEqual([]);
    end(new Response('борщ'));
    await fetching;

    expect(fakeCaches.cacheNames()).toEqual([]);
  });

  it('says when there is no room for a file', async () => {
    const cache = await fakeCaches.open(COVER_CACHE);
    vi.spyOn(cache, 'put').mockRejectedValue(new DOMException('', 'QuotaExceededError'));

    const fits = await recipeCovers.fetch(URL_OF_COVER, () =>
      Promise.resolve(new Response('борщ')),
    );

    expect(fits).toBe(false);
  });

  it('tells a file that can’t be kept for another reason from one with no room', async () => {
    const cache = await fakeCaches.open(COVER_CACHE);
    vi.spyOn(cache, 'put').mockRejectedValue(new DOMException('', 'UnknownError'));

    await expect(
      recipeCovers.fetch(URL_OF_COVER, () => Promise.resolve(new Response('борщ'))),
    ).rejects.toThrow();
  });
});
