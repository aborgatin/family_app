import { useCallback, useMemo } from 'react';
import { useSession } from '@/features/auth';
import type { Visibility } from '@/features/lists';
import { byId, deleteRow, upsertRow, useRows, useTablePulled, type LocalLoad } from '@/shared/sync';

/** A Folder as the local store keeps it (the fields the sync pull sends). */
export interface Folder {
  id: string;
  name: string;
  visibility: Visibility;
  /** The Owner's Member id. */
  ownerId: string;
  /** The Folder «Моё» the server made for its Owner, whatever it is called now. */
  starting?: boolean;
  /** The icon's picture and colour, codes of the shared icon set; none: the default. */
  icon?: string | null;
  iconColor?: string | null;
}

/** What a Member writes: name and Visibility when creating, the changed fields afterwards. */
export interface FolderDetails {
  name: string;
  visibility: Visibility;
  icon?: string;
  iconColor?: string;
}

/** A Folder with whether the Member pinned it and Muted it. */
export interface ShownFolder extends Folder {
  pinned: boolean;
  muted: boolean;
}

/** A Member's own Pin or Mute of a Folder: while there is one, it is pinned or Muted. */
interface FolderMark {
  id: string;
  folderId: string;
}

/** Marks the Folder unless it is; unmarking deletes every mark of it (two devices make two). */
async function setMarked(
  table: 'folder_pin' | 'folder_mute',
  marks: readonly FolderMark[] | undefined,
  folderId: string,
  value: boolean,
) {
  const own = (marks ?? []).filter((mark) => mark.folderId === folderId);
  if (!value) for (const mark of own) await deleteRow(table, mark.id);
  else if (own.length === 0) await upsertRow(table, crypto.randomUUID(), { folderId });
}

/** Names compare the Russian way («ё» with «е»), as Lists' do. */
const byName = new Intl.Collator('ru');

/** Folders are created with an id the client generates (S3). */
export function newFolderId(): string {
  return crypto.randomUUID();
}

/**
 * Every Folder the Member sees (the pull never brings the other Member's Private ones), in the
 * order of «Ссылки»: the pinned ones, then by name. The only data access for Folders, their
 * Pins and Mutes: it reads the local store and writes through the Outbox (S4), so it works the same
 * offline.
 * `loading` until a pull has brought the Folders, so a new device doesn't say there are none.
 */
export function useFolders() {
  const memberId = useSession().session.member?.id;
  const rows = useRows('folder') as unknown as Folder[] | undefined;
  const pins = useRows('folder_pin') as FolderMark[] | undefined;
  const mutes = useRows('folder_mute') as FolderMark[] | undefined;
  const pulled = useTablePulled('folder');

  const load = useMemo<LocalLoad<ShownFolder>>(() => {
    if (rows === undefined || pins === undefined || mutes === undefined || pulled !== true) {
      return { status: 'loading' };
    }
    const pinned = new Set(pins.map(({ folderId }) => folderId));
    const muted = new Set(mutes.map(({ folderId }) => folderId));
    return {
      status: 'ready',
      value: rows
        .map((folder) => ({
          ...folder,
          pinned: pinned.has(folder.id),
          muted: muted.has(folder.id),
        }))
        .sort(
          (a, b) =>
            Number(b.pinned) - Number(a.pinned) || byName.compare(a.name, b.name) || byId(a, b),
        ),
    };
  }, [rows, pins, mutes, pulled]);

  /** Creates the Folder under an id from `newFolderId()`; the Member is its Owner at once. */
  const create = useCallback(
    (id: string, details: FolderDetails) =>
      upsertRow('folder', id, { ...details }, { ownerId: memberId }),
    [memberId],
  );
  const change = useCallback(
    (id: string, fields: Partial<FolderDetails>) => upsertRow('folder', id, fields),
    [],
  );
  /** Deletes the Folder; the server deletes its Links with it. */
  const remove = useCallback((id: string) => deleteRow('folder', id), []);
  const setPinned = useCallback(
    (folderId: string, value: boolean) => setMarked('folder_pin', pins, folderId, value),
    [pins],
  );
  /** Mutes a Shared Folder («Без уведомлений»), or lets its Notifications come again. */
  const setMuted = useCallback(
    (folderId: string, value: boolean) => setMarked('folder_mute', mutes, folderId, value),
    [mutes],
  );

  return { load, create, change, remove, setPinned, setMuted };
}

/** The Folder with this id, once loaded and while the Member sees it. */
export function folderOf(
  load: LocalLoad<ShownFolder>,
  id: string | undefined,
): ShownFolder | undefined {
  return load.status === 'ready' ? load.value.find((folder) => folder.id === id) : undefined;
}
