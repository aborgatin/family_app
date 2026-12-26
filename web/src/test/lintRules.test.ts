import { resolve } from 'node:path';
import { ESLint } from 'eslint';
import { beforeAll, describe, expect, it } from 'vitest';

// The project's own lint rules, run through the ESLint API on small snippets. Type-checked linting
// needs a file the TypeScript project knows, so each snippet is linted as the text of an existing
// file of the kind under test.
const eslint = new ESLint({ cwd: resolve(import.meta.dirname, '../..') });

const FEATURE_FILE = 'src/features/lists/dueDates.ts';
const DATES_MODULE = 'src/shared/dates/index.ts';
const SHARED_UI_FILE = 'src/shared/ui/PictureStrip.tsx';
const TEST_FILE = 'src/features/lists/items.test.tsx';
const OLDER_STORE = 'src/test/olderStore.ts';
const SORTABLE = 'src/test/sortable.ts';

// The first type-checked lint builds the TypeScript program (8 s on a CI runner), so it runs here,
// with its own limit, rather than inside the first test's 5 s.
beforeAll(async () => {
  await eslint.lintText('', { filePath: FEATURE_FILE });
}, 60_000);

async function messages(code: string, filePath: string, ruleId: string): Promise<string[]> {
  const [result] = await eslint.lintText(code, { filePath });
  return (result?.messages ?? []).filter((m) => m.ruleId === ruleId).map((m) => m.message);
}

describe('reuse/dates-from-shared-dates', () => {
  const RULE = 'reuse/dates-from-shared-dates';
  const handParsed = `export const parts = (day: string) => day.split('-').map(Number);\n`;

  it('rejects a date string split by hand, naming @/shared/dates', async () => {
    const found = await messages(handParsed, FEATURE_FILE, RULE);
    expect(found).toHaveLength(1);
    expect(found[0]).toContain('@/shared/dates');
  });

  it('rejects a hand-written date pattern', async () => {
    const found = await messages(
      `export const isDay = (s: string) => /^\\d{4}-\\d{2}-\\d{2}$/.test(s);\n`,
      FEATURE_FILE,
      RULE,
    );
    expect(found).toHaveLength(1);
  });

  it('allows it inside @/shared/dates', async () => {
    expect(await messages(handParsed, DATES_MODULE, RULE)).toEqual([]);
  });

  it('rejects a date pattern built with new RegExp', async () => {
    const found = await messages(
      `export const isDay = (s: string) => new RegExp('^\\\\d{4}-\\\\d{2}').test(s);\n`,
      FEATURE_FILE,
      RULE,
    );
    expect(found).toHaveLength(1);
  });

  it('leaves splits that are not dates alone', async () => {
    const other = `export const words = (s: string) => s.split(' ');
export const prefix = (id: string) => id.split('-')[0];\n`;
    expect(await messages(other, FEATURE_FILE, RULE)).toEqual([]);
  });
});

describe('reuse/sideways-scroll-has-own-swipes', () => {
  const RULE = 'reuse/sideways-scroll-has-own-swipes';
  const strip = (classes: string, attributes = '') =>
    `export const Strip = () => <div ${attributes} className=${classes} />;\n`;

  it.each(["'flex overflow-x-auto'", "'overflow-x-scroll'", '{`snap-x ${String(1)}`}'])(
    'rejects %s in a file without OWN_SWIPES, naming it',
    async (classes) => {
      const found = await messages(strip(classes), SHARED_UI_FILE, RULE);
      expect(found).toHaveLength(1);
      expect(found[0]).toContain('OWN_SWIPES');
    },
  );

  it('allows it where the file spreads OWN_SWIPES', async () => {
    const marked =
      `import { OWN_SWIPES } from './swipeAreas';\n` +
      strip("'overflow-x-auto'", '{...OWN_SWIPES}');
    expect(await messages(marked, SHARED_UI_FILE, RULE)).toEqual([]);
  });

  it('leaves other overflow alone', async () => {
    expect(
      await messages(strip("'overflow-x-clip overflow-y-auto'"), SHARED_UI_FILE, RULE),
    ).toEqual([]);
  });
});

describe('testing-library async rules', () => {
  const lint = async (body: string) => {
    const code = `import { fireEvent, screen, waitFor } from '@testing-library/react';
import { expect, it } from 'vitest';
it('x', async () => {
${body}
});
`;
    const [result] = await eslint.lintText(code, { filePath: TEST_FILE });
    return (result?.messages ?? [])
      .map((m) => m.ruleId)
      .filter((rule) => rule?.startsWith('testing-library/'));
  };

  it('rejects an un-awaited waitFor', async () => {
    expect(await lint(`  void waitFor(() => { expect(1).toBe(1); });`)).toContain(
      'testing-library/await-async-utils',
    );
  });

  it('rejects waiting for a getBy query instead of findBy', async () => {
    expect(await lint(`  await waitFor(() => screen.getByText('Молоко'));`)).toContain(
      'testing-library/prefer-find-by',
    );
  });

  it('rejects a side effect inside waitFor', async () => {
    expect(
      await lint(`  await waitFor(() => {
    fireEvent.click(screen.getByRole('button'));
  });`),
    ).toContain('testing-library/no-wait-for-side-effects');
  });

  it('allows awaiting a findBy query', async () => {
    expect(await lint(`  expect(await screen.findByText('Молоко')).toBeVisible();`)).toEqual([]);
  });
});

describe('reuse/store-versions-in-older-store', () => {
  const RULE = 'reuse/store-versions-in-older-store';
  const declared = `import Dexie from 'dexie';
const older = new Dexie('family');
older.version(1).stores({ list: 'id' });
`;

  it('rejects a test declaring the store versions, naming @/test/olderStore', async () => {
    const found = await messages(declared, TEST_FILE, RULE);
    expect(found).toHaveLength(1);
    expect(found[0]).toContain('@/test/olderStore');
  });

  it('allows it in @/test/olderStore', async () => {
    expect(await messages(declared, OLDER_STORE, RULE)).toEqual([]);
  });
});

describe('reuse/list-layout-from-sortable', () => {
  const RULE = 'reuse/list-layout-from-sortable';
  const faked = `import { vi } from 'vitest';
vi.spyOn(Element.prototype, 'getBoundingClientRect').mockReturnValue(new DOMRect());
`;

  it('rejects a test faking the layout, naming @/test/sortable', async () => {
    const found = await messages(faked, TEST_FILE, RULE);
    expect(found).toHaveLength(1);
    expect(found[0]).toContain('@/test/sortable');
  });

  it('allows it in @/test/sortable', async () => {
    expect(await messages(faked, SORTABLE, RULE)).toEqual([]);
  });
});

describe('the service worker imports only shared (M3)', () => {
  const RULE = 'no-restricted-imports';
  const WORKER_FILE = 'src/serviceWorker/notificationClick.ts';

  it.each(['@/features/lists', '@/app/routes'])('rejects importing %s', async (from) => {
    const found = await messages(`export { x } from '${from}';\n`, WORKER_FILE, RULE);
    expect(found).toHaveLength(1);
  });

  it('allows @/shared', async () => {
    const found = await messages(`export { dayParts } from '@/shared/dates';\n`, WORKER_FILE, RULE);
    expect(found).toEqual([]);
  });
});

describe('n1: "author" is the Ideas’ and a Kept page’s term (GLOSSARY "Idea", "Kept page", N1’s exception)', () => {
  const RULE = 'no-restricted-syntax';
  const named = `export const authorId = 'x';\n`;

  it('rejects it elsewhere, naming Creator', async () => {
    const found = await messages(named, FEATURE_FILE, RULE);
    expect(found).toHaveLength(1);
    expect(found[0]).toContain('Creator');
  });

  it('allows it in the Ideas and in the Links, code and tests', async () => {
    expect(await messages(named, 'src/features/links/useKeptPage.ts', RULE)).toEqual([]);
    expect(await messages(named, 'src/features/ideas/useIdeas.ts', RULE)).toEqual([]);
    expect(await messages(named, 'src/features/ideas/ideas.test.tsx', RULE)).toEqual([]);
  });

  it('still rejects the other avoid-words and the screen rules there', async () => {
    expect(
      await messages(`export const userId = 'x';\n`, 'src/features/ideas/useIdeas.ts', RULE),
    ).toHaveLength(1);
    expect(
      await messages(
        `export const X = () => <button />;\n`,
        'src/features/ideas/IdeasPage.tsx',
        RULE,
      ),
    ).toHaveLength(1);
  });
});

describe('n1: "note" is a Link’s and a Recipe’s own term (GLOSSARY "Link", "Recipe", N1’s exception)', () => {
  const RULE = 'no-restricted-syntax';
  const named = `export const note = 'x';\n`;

  it('rejects it elsewhere, the Ideas too, naming Description', async () => {
    const found = await messages(named, FEATURE_FILE, RULE);
    expect(found).toHaveLength(1);
    expect(found[0]).toContain('Description');
    expect(await messages(named, 'src/features/ideas/useIdeas.ts', RULE)).toHaveLength(1);
  });

  it.each([
    ['links', 'useLinks', 'LinksPage'],
    ['recipes', 'useRecipes', 'RecipesPage'],
  ])('allows it in %s, code and tests, and nothing else', async (folder, hook, page) => {
    const code = `src/features/${folder}/${hook}.ts`;
    expect(await messages(named, code, RULE)).toEqual([]);
    expect(await messages(named, `src/features/${folder}/${folder}.test.tsx`, RULE)).toEqual([]);
    // Another avoid-word and the screen rules still are findings there.
    expect(await messages(`export const userId = 'x';\n`, code, RULE)).toHaveLength(1);
    expect(
      await messages(
        `export const X = () => <button />;\n`,
        `src/features/${folder}/${page}.tsx`,
        RULE,
      ),
    ).toHaveLength(1);
  });
});
