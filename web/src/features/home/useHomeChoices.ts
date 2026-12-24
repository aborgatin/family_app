import { useCallback, useMemo } from 'react';
import { useSession } from '@/features/auth';
import { nameBasedId, upsertRow, upsertRows, useRows, useTablePulled } from '@/shared/sync';
import { positionAfterMove, risingPositions } from '@/shared/ui';

const TABLE = 'module_choice';

/**
 * A `module_choice` row on the local store: a Member's choice about one Module or Home block
 * (GLOSSARY). The pull brings only the Member's own.
 */
interface HomeChoice {
  id: string;
  /** What it is about (`Choosable.code`); a code this app doesn't know is ignored. */
  module: string;
  /** `null`, or absent on a row made here: the Member never chose, so the default. */
  shown?: boolean | null;
  /** `null` or absent: no place, so after everything that has one. */
  position?: number | null;
}

/** Something Home shows that a Member can hide and move. */
export interface Choosable {
  /** What the choice about it is stored under: unique among them all, and never changes. */
  code: string;
  /** Whether Home shows it to a Member who never chose. */
  shownByDefault: boolean;
}

/** It as this Member's Home has it. */
export type Chosen<T> = T & {
  /** Whether Home shows it: the Member's choice, else its default. */
  shown: boolean;
  /** It can't be switched off now (`useHomeLayout`). */
  locked?: boolean;
  position: number | undefined;
};

/** What `useHomeChoices` gives: a list as the Member arranged it, and the changes to it. */
export interface HomeChoices<T> {
  /** Every one, hidden ones too, in the Member's order; `undefined` until the first local read. */
  items: Chosen<T>[] | undefined;
  /** Whether a pull has brought the choices made on the Member's other devices. */
  pulled: boolean;
  setShown: (code: string, shown: boolean) => Promise<void>;
  /**
   * Moves the one of `code` to index `to` of the list. The first move gives every one a place, so
   * one added to the app later comes last; after it only the moved one's is sent.
   */
  move: (code: string, to: number) => Promise<void>;
}

/** `items` with the Member's choices, in the Member's order. */
function chosen<T extends Choosable>(
  items: readonly T[],
  choices: readonly HomeChoice[],
): Chosen<T>[] {
  const byCode = new Map(choices.map((choice) => [choice.module, choice]));
  const placeOf = (item: Chosen<T>) => item.position ?? Infinity;
  return (
    items
      .map((item) => {
        const choice = byCode.get(item.code);
        return {
          ...item,
          shown: choice?.shown ?? item.shownByDefault,
          position: choice?.position ?? undefined,
        };
      })
      // The sort is stable: those in one place, or with none, stay in the app's order.
      .sort((a, b) => (placeOf(a) === placeOf(b) ? 0 : placeOf(a) - placeOf(b)))
  );
}

/**
 * `all` (one list a Member arranges, in the app's own order; the same array on every render) with
 * the Member's choices, and every change to them: the only data access for these choices. It reads
 * the local store and writes through the Outbox (S4), so it works the same offline. One row per
 * code, its id the UUID v5 of the code in the Member's id (sync.md), so every device changes a
 * choice in the same row; whether it shows and its place are apart (Last write wins per field), so
 * a move never stores a choice to show. Until `pulled` the choices are unknown: `items` shows the
 * defaults, and a move, which places every one, would replace the order set on another device.
 */
export function useHomeChoices<T extends Choosable>(all: readonly T[]): HomeChoices<T> {
  const rows = useRows(TABLE) as HomeChoice[] | undefined;
  const pulled = useTablePulled(TABLE) === true;
  const memberId = useSession().session.member?.id;
  const items = useMemo(() => (rows === undefined ? undefined : chosen(all, rows)), [all, rows]);

  const choiceId = useCallback(
    (code: string) => {
      if (memberId === undefined) throw new Error('No Member logged in');
      return nameBasedId(memberId, code);
    },
    [memberId],
  );

  const setShown = useCallback(
    async (code: string, shown: boolean) => {
      await upsertRow(TABLE, choiceId(code), { module: code, shown });
    },
    [choiceId],
  );

  async function move(code: string, to: number) {
    if (items === undefined) return;
    const positions = risingPositions(items.map((item) => item.position));
    const from = items.findIndex((item) => item.code === code);
    const position = positionAfterMove(positions, from, to);
    if (position === undefined) return;
    await upsertRows(
      items.map((item, index) => ({
        table: TABLE,
        id: choiceId(item.code),
        fields: { module: item.code, position: index === from ? position : positions[index] },
      })),
    );
  }

  return { items, pulled, setShown, move };
}
