import { useCallback } from 'react';
import { byId, useSyncedRows } from '@/shared/sync';
import { trimmedOrNone } from '@/shared/text';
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

/** Display order: by position, ties broken by id. */
function inOrder(areas: LifeArea[]): LifeArea[] {
  return [...areas].sort((a, b) => a.position - b.position || byId(a, b));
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

  /**
   * Adds a Life area at the end, with an id from `newLifeAreaId()`; both fields trimmed, a blank
   * Anchor is none.
   */
  async function add(id: string, name: string, anchor: string) {
    const last = areas.at(-1);
    const position = last === undefined ? 1 : last.position + 1;
    const saved = trimmedOrNone(anchor);
    await save(id, { name: name.trim(), ...(saved !== null && { anchor: saved }), position });
  }

  /** Renames it, trimmed; resolves with the Life area as saved. */
  const rename = useCallback(
    async (area: LifeArea, name: string): Promise<LifeArea> => {
      const trimmed = name.trim();
      await save(area.id, { name: trimmed });
      return { ...area, name: trimmed };
    },
    [save],
  );

  /** Sets the Anchor, trimmed; blank clears it. Resolves with the Life area as saved. */
  const anchorTo = useCallback(
    async (area: LifeArea, anchor: string): Promise<LifeArea> => {
      const saved = trimmedOrNone(anchor);
      await save(area.id, { anchor: saved });
      return { ...area, anchor: saved };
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
