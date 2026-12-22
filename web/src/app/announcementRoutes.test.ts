import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { matchRoutes } from 'react-router';
import { describe, expect, it } from 'vitest';
import { ANNOUNCEMENT_LIST_PATH } from '@/features/notifications';
import { routes } from './routes';

// The web half of the Announcement catalog guard (spec #120 "Testing Decisions", D3): every `url`
// in the backend's catalog is a screen of this app's router, so a tap never opens a blank page. The
// backend's AnnouncementCatalogFileTest checks ids, lengths and the `/` prefix. So is the url the
// server writes into the Update summary push (spec #219), read from the Java source. The web CI
// job's path filter includes both files, so a backend-only change runs this test.
const CATALOG = resolve(
  import.meta.dirname,
  '../../../backend/src/main/resources/announcements.json',
);
const ANNOUNCEMENTS_JAVA = resolve(
  import.meta.dirname,
  '../../../backend/src/main/java/io/github/aborgatin/familyapp/notifications/announcement/Announcements.java',
);

/** The value of the Java string constant `name`: `static final String name = "…";`. */
function javaString(name: string): string {
  const source = readFileSync(ANNOUNCEMENTS_JAVA, 'utf8');
  const value = new RegExp(`\\b${name}\\s*=\\s*"([^"]*)"`).exec(source)?.[1];
  if (value === undefined) throw new Error(`Announcements.java has no String constant ${name}`);
  return value;
}

interface CatalogEntry {
  id: string;
  url?: string;
}

const entries = JSON.parse(readFileSync(CATALOG, 'utf8')) as CatalogEntry[];

function isScreen(url: string): boolean {
  const { pathname } = new URL(url, 'https://family.invalid');
  const match = matchRoutes(routes, pathname)?.at(-1);
  // `*` answers every other address, with «Такой страницы нет» (#232): it is no screen.
  return match !== undefined && match.route.path !== '*';
}

describe('the Announcement catalog', () => {
  it('opens only screens the app has', () => {
    const unknown = entries.filter((e) => e.url !== undefined && !isScreen(e.url)).map((e) => e.id);

    expect(unknown).toEqual([]);
  });

  it('may open «Списки» (spec #208: the release’s «Что нового»)', () => {
    expect(isScreen('/lists')).toBe(true);
  });

  it('may open «Что нового» (spec #219: the Update summary’s url)', () => {
    expect(isScreen('/whats-new')).toBe(true);
  });
});

describe('an address no screen has', () => {
  it('is not a screen, though the app answers it (`*`, #232)', () => {
    expect(isScreen('/no-such-screen')).toBe(false);
  });
});

describe('the Update summary', () => {
  it('opens a screen the app has: the Announcement list', () => {
    const url = javaString('ANNOUNCEMENT_LIST_URL');

    expect(isScreen(url)).toBe(true);
    expect(url).toBe(ANNOUNCEMENT_LIST_PATH);
  });
});
