import { useCallback } from 'react';
import { useSyncedRows, type LocalLoad } from '@/shared/sync';
import { positionAfterMove } from '@/shared/ui';

/** A Life area (GLOSSARY): one part of the Member's life on their wheel. */
export interface LifeArea {
  id: string;
  memberId: string;
  name: string;
  /** The Member's words for what a rating means («8 — тренируюсь 3 раза в неделю»). */
  anchor: string | null;
  position: number;
}

export type LifeAreasLoad = LocalLoad<LifeArea>;

/** Display order: by position, ties broken by id. */
function inOrder(areas: LifeArea[]): LifeArea[] {
  return [...areas].sort((a, b) =>
    a.position === b.position ? (a.id < b.id ? -1 : a.id > b.id ? 1 : 0) : a.position - b.position,
  );
}

/** A new Life area's id, made on the device (S3) once when its sheet opens. */
export function newLifeAreaId(): string {
  return crypto.randomUUID();
}

/**
 * The Member's Life areas and every change to them: the only data access of the editor. It reads
 * the local store and writes through the Outbox (S4), so it works the same offline. Each write
 * sends only what it changes (Last write wins per field): a rename the name, an Anchor the anchor,
 * a move the position. There is no limit on their number.
 */
export function useLifeAreas() {
  const { load, save, remove: removeRow } = useSyncedRows<LifeArea>('life_area', inOrder);
  const areas = load.status === 'ready' ? load.value : [];

  /** Adds a Life area at the end, with an id from `newLifeAreaId()`; a blank Anchor is none. */
  async function add(id: string, name: string, anchor: string) {
    const last = areas.at(-1);
    const position = last === undefined ? 1 : last.position + 1;
    const trimmed = anchor.trim();
    await save(id, { name, ...(trimmed !== '' && { anchor: trimmed }), position });
  }

  const rename = useCallback(
    async (area: LifeArea, name: string) => {
      await save(area.id, { name });
    },
    [save],
  );

  /** Sets the Anchor, trimmed; blank clears it. */
  const anchorTo = useCallback(
    async (area: LifeArea, anchor: string) => {
      const trimmed = anchor.trim();
      await save(area.id, { anchor: trimmed === '' ? null : trimmed });
    },
    [save],
  );

  /** Moves a Life area to index `to` of the list. */
  async function move(area: LifeArea, to: number) {
    const position = positionAfterMove(
      areas.map((a) => a.position),
      areas.findIndex((a) => a.id === area.id),
      to,
    );
    if (position === undefined) return;
    await save(area.id, { position });
  }

  async function remove(area: LifeArea) {
    await removeRow(area.id);
  }

  return { load, add, rename, anchorTo, move, remove };
}
