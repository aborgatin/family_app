import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { describe, expect, it } from 'vitest';
import { ICON_COLORS } from './IconSquare';
import { ICON_PICTURES } from './iconSet';

// The fixed icon set is written twice (ticket #212): here and in the backend's `IconSet`,
// which rejects any other code. This test reads the Java source so the two cannot drift apart: a
// picture the server lacks would be rejected on save, one the web lacks would show the default icon.
// The web CI job's path filter includes `IconSet.java`, so a backend-only change runs it.
const ICON_SET_JAVA = resolve(
  import.meta.dirname,
  '../../../../backend/src/main/java/io/github/aborgatin/familyapp/icon/IconSet.java',
);

/** The string literals of the Java constant `name`: `static final Set<String> name = Set.of(…);`. */
function javaSet(source: string, name: string): string[] {
  const body = new RegExp(`\\b${name}\\s*=\\s*Set\\.of\\(([^)]*)\\)`).exec(source)?.[1];
  if (body === undefined) throw new Error(`IconSet.java has no Set.of constant ${name}`);
  return [...body.matchAll(/"([^"]*)"/g)].map((match) => match[1] ?? '');
}

const source = readFileSync(ICON_SET_JAVA, 'utf8');

describe('the icon set', () => {
  it('has the same pictures as the backend', () => {
    expect([...ICON_PICTURES].sort()).toEqual(javaSet(source, 'PICTURES').sort());
  });

  it('has the same colours as the backend', () => {
    expect([...ICON_COLORS].sort()).toEqual(javaSet(source, 'COLORS').sort());
  });
});
