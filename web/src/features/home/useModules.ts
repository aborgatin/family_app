import { useCallback, useMemo } from 'react';
import { useSession } from '@/features/auth';
import { nameBasedId, upsertRow, upsertRows, useRows } from '@/shared/sync';
import { positionAfterMove } from '@/shared/ui';
import { MODULES, type ModuleId } from './modules';

const TABLE = 'module_choice';

/** A Module choice row (GLOSSARY) on the local store: the pull brings only the Member's own. */
interface ModuleChoice {
  id: string;
  /** The Module's id; one this app doesn't know (an older app, a removed Module) is ignored. */
  module: string;
  /** `null`, or absent on a row made here: the Member never chose, so the Module's default. */
  shown?: boolean | null;
  /** `null` or absent: no place, so after every Module that has one. */
  position?: number | null;
}

/** A Module as this Member's Home has it. */
export type ChosenModule = (typeof MODULES)[number] & {
  /** Whether Home shows it: the Member's choice, else on unless it is a trial. */
  shown: boolean;
  position: number | undefined;
};

/** The Modules with the Member's choices, in the Member's order. */
function chosen(choices: readonly ModuleChoice[]): ChosenModule[] {
  const byModule = new Map(choices.map((choice) => [choice.module, choice]));
  const placeOf = (module: ChosenModule) => module.position ?? Infinity;
  return (
    MODULES.map((module) => {
      const choice = byModule.get(module.id);
      return {
        ...module,
        shown: choice?.shown ?? module.state !== 'trial',
        position: choice?.position ?? undefined,
      };
    })
      // The sort is stable: Modules in one place, or with none, stay in the app's order.
      .sort((a, b) => (placeOf(a) === placeOf(b) ? 0 : placeOf(a) - placeOf(b)))
  );
}

/**
 * The Modules' positions in their order, each above the one before: a Module without a place, or in
 * the same place as another (two devices moving offline), gets the next one.
 */
function risingPositions(modules: readonly ChosenModule[]): number[] {
  let previous: number | undefined;
  return modules.map(({ position }) => {
    if (previous === undefined) previous = position ?? 1;
    else previous = position !== undefined && position > previous ? position : previous + 1;
    return previous;
  });
}

/**
 * The Modules as the Member chose them, every one, hidden ones too, in their order (`undefined`
 * until the first local read), and every change to them: the only data access for Module choices. It
 * reads the local store and writes through the Outbox (S4), so it works the same offline. One row
 * per Module, its id the UUID v5 of the Module in the Member's id (sync.md), so every device
 * changes a Module in the same row; whether it shows and its place are apart (Last write wins per
 * field), so a move never stores a choice to show.
 */
export function useModules() {
  const rows = useRows(TABLE) as ModuleChoice[] | undefined;
  const memberId = useSession().session.member?.id;
  const modules = useMemo(() => (rows === undefined ? undefined : chosen(rows)), [rows]);

  const choiceId = useCallback(
    (module: ModuleId) => {
      if (memberId === undefined) throw new Error('No Member logged in');
      return nameBasedId(memberId, module);
    },
    [memberId],
  );

  const setShown = useCallback(
    async (module: ModuleId, shown: boolean) => {
      await upsertRow(TABLE, choiceId(module), { module, shown });
    },
    [choiceId],
  );

  /**
   * Moves a Module to index `to` of the list. The first move gives every Module a place, so one
   * added to the app later comes last; after it only the moved one's is sent.
   */
  async function move(module: ModuleId, to: number) {
    if (modules === undefined) return;
    const positions = risingPositions(modules);
    const from = modules.findIndex(({ id }) => id === module);
    const position = positionAfterMove(positions, from, to);
    if (position === undefined) return;
    await upsertRows(
      modules.map(({ id }, index) => ({
        table: TABLE,
        id: choiceId(id),
        fields: { module: id, position: index === from ? position : positions[index] },
      })),
    );
  }

  return { modules, setShown, move };
}
