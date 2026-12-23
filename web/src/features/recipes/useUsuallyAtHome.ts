import { useMemo } from 'react';
import { ingredientKey } from '@/shared/ingredientNames';
import { nameBasedId, useRows, useTablePulled, type RowWrite } from '@/shared/sync';

const TABLE = 'usually_at_home';

/** The namespace of the rows' ids, the server's too (`recipes.UsuallyAtHome`); never changes. */
const NAMESPACE = '5b1f0a52-6c0e-4d0b-9a63-0e6f8f3d2c17';

interface AtHomeRow {
  id: string;
  /** The name's `ingredientKey`. */
  name: string;
  atHome: boolean;
}

/**
 * The id of a name's row: the UUID v5 of its key, so two devices teaching it one name offline
 * write one row (sync.md "Client UUIDs").
 */
export function usuallyAtHomeId(name: string): string {
  return nameBasedId(NAMESPACE, ingredientKey(name));
}

/** «Обычно есть дома» (GLOSSARY "Usually at home"), the Family's, for every Shopping list. */
export interface UsuallyAtHome {
  has: (name: string) => boolean;
  /** The write that puts the name there, or takes it out. */
  write: (name: string, atHome: boolean) => RowWrite;
}

/**
 * Reads this device's rows. `undefined` until a pull has brought them: without the Defaults and
 * what the other Member taught it, everything would look like something to buy (S8).
 */
export function useUsuallyAtHome(): UsuallyAtHome | undefined {
  const rows = useRows(TABLE) as AtHomeRow[] | undefined;
  const pulled = useTablePulled(TABLE) === true;
  return useMemo(() => {
    if (rows === undefined || !pulled) return undefined;
    const atHome = new Set(rows.filter((row) => row.atHome).map((row) => row.name));
    return {
      has: (name) => atHome.has(ingredientKey(name)),
      write: (name, there) => ({
        table: TABLE,
        id: usuallyAtHomeId(name),
        fields: { name: ingredientKey(name), atHome: there },
      }),
    };
  }, [rows, pulled]);
}
