import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { describe, expect, it } from 'vitest';
import { ICON_COLORS } from '@/shared/ui';
import { LIST_ICON_PICTURES } from './listIconSets';

// The fixed List icon sets are written twice (ticket #212): here and in the backend's `ListIcons`,
// which rejects any other code. This test reads the Java source so the two cannot drift apart: a
// picture the server lacks would be rejected on save, one the web lacks would show the kind's icon.
// The web CI job's path filter includes `ListIcons.java`, so a backend-only change runs it.
const LIST_ICONS_JAVA = resolve(
  import.meta.dirname,
  '../../../../backend/src/main/java/io/github/aborgatin/familyapp/lists/list/ListIcons.java',
);

/** The string literals of the Java constant `name`: `static final Set<String> name = Set.of(…);`. */
function javaSet(source: string, name: string): string[] {
  const body = new RegExp(`\\b${name}\\s*=\\s*Set\\.of\\(([^)]*)\\)`).exec(source)?.[1];
  if (body === undefined) throw new Error(`ListIcons.java has no Set.of constant ${name}`);
  return [...body.matchAll(/"([^"]*)"/g)].map((match) => match[1] ?? '');
}

const source = readFileSync(LIST_ICONS_JAVA, 'utf8');

describe('the List icon sets', () => {
  it('has the same pictures as the backend', () => {
    expect([...LIST_ICON_PICTURES].sort()).toEqual(javaSet(source, 'PICTURES').sort());
  });

  it('has the same colours as the backend', () => {
    expect([...ICON_COLORS].sort()).toEqual(javaSet(source, 'COLORS').sort());
  });
});
