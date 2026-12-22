import { useCallback, useMemo } from 'react';
import { useSession } from '@/features/auth';
import { ApiError } from '@/shared/api';
import { byId, deleteRow, upsertRow, useRows, type LocalLoad } from '@/shared/sync';
import { addressProblem } from './linkAddress';
import { useFolders, type ShownFolder } from './useFolders';

const MAX_TITLE = 300;
const MAX_NOTE = 4000;

/** A Link as the local store keeps it (the fields the sync pull sends). */
interface LinkRow {
  id: string;
  folderId: string;
  address: string;
  title: string | null;
  note: string | null;
  creatorId: string;
  /** ISO-8601: the server's moment, this device's until its copy arrives. */
  createdAt: string;
  /**
   * The Folder this device saved the Link into, only until the server's copy arrives: which Folder
   * was used last while the server doesn't know yet (`folderToOffer`).
   */
  savedHereInto?: string;
}

/** A Link the Member sees, with its Folder. */
export interface Link extends LinkRow {
  folder: ShownFolder;
}

/** What a Member writes about a Link, as typed. */
export interface LinkDetails {
  address: string;
  title: string;
  note: string;
}

type DetailCode = 'required' | 'address.invalid' | 'too_long';

/** What is wrong with the details as typed: field → error code; empty when they can be saved. */
export function detailProblems(
  details: Partial<LinkDetails>,
): Partial<Record<keyof LinkDetails, DetailCode>> {
  const { address, title = '', note = '' } = details;
  const problem = address === undefined ? undefined : addressProblem(address);
  return {
    ...(problem !== undefined && { address: problem }),
    ...(title.trim().length > MAX_TITLE && { title: 'too_long' }),
    ...(note.trim().length > MAX_NOTE && { note: 'too_long' }),
  };
}

/** Links are created with an id the client generates (S3). */
export function newLinkId(): string {
  return crypto.randomUUID();
}

/** What a Link's row is called: its title, without one its note, without a note its address. */
export function shownName(link: Pick<LinkRow, 'title' | 'note' | 'address'>): string {
  return link.title ?? link.note ?? link.address;
}

/** Newest first; those the server hasn't seen yet before the others, whatever this device's clock. */
function newestFirst(a: LinkRow, b: LinkRow): number {
  return (
    Number(b.savedHereInto !== undefined) - Number(a.savedHereInto !== undefined) ||
    Date.parse(b.createdAt) - Date.parse(a.createdAt) ||
    byId(a, b)
  );
}

/**
 * The Folder to offer first for a new Link: the one this Member last saved a Link into themselves
 * (on this device while the server doesn't know it yet, else as the server says); if they don't see
 * it any more, their own «Моё», else the first Folder shown. `undefined` without any Folder.
 */
function folderToOffer(
  folders: readonly ShownFolder[],
  links: readonly LinkRow[],
  lastFolderId: string | undefined,
  memberId: string | undefined,
): ShownFolder | undefined {
  const [savedHere] = links.filter((link) => link.savedHereInto !== undefined).sort(newestFirst);
  const last = savedHere?.savedHereInto ?? lastFolderId;
  return (
    folders.find(({ id }) => id === last) ??
    folders.find(({ starting, ownerId }) => starting === true && ownerId === memberId) ??
    folders[0]
  );
}

/**
 * The Folders a Link can be in after a move, its own included: every one the Member sees, but the
 * other Member's Link can't leave a Shared Folder for a Private one (the server refuses it too).
 */
export function foldersFor(
  link: Link,
  folders: readonly ShownFolder[],
  memberId: string | undefined,
): ShownFolder[] {
  const stays = link.folder.visibility === 'SHARED' && link.creatorId !== memberId;
  return folders.filter(({ visibility }) => !stays || visibility === 'SHARED');
}

/** As the search compares texts: in lower case, «ё» as «е» (the server's `LinkQueries.searched`). */
function searched(text: string): string {
  return text.toLowerCase().replaceAll('ё', 'е');
}

/** The Links whose title, note or address contains `text`, ignoring case and ё/е. */
export function findLinks(links: readonly Link[], text: string): Link[] {
  const wanted = searched(text.trim());
  return links.filter(({ title, note, address }) =>
    [title, note, address].some((field) => field !== null && searched(field).includes(wanted)),
  );
}

/** `null` for a blank text: the Link has none. */
function textOrNone(text: string): string | null {
  const trimmed = text.trim();
  return trimmed === '' ? null : trimmed;
}

/**
 * Every Link the Member sees, newest first, each with its Folder, the Folders themselves
 * (`useFolders`), and the ways to change Links: the only data access for them. It reads the local
 * store and writes through the Outbox (S4), so it works the same offline.
 */
export function useLinks() {
  const memberId = useSession().session.member?.id;
  const folders = useFolders();
  const rows = useRows('link') as unknown as LinkRow[] | undefined;
  const lastFolders = useRows('last_folder') as { id: string; folderId: string }[] | undefined;
  const foldersLoad = folders.load;

  const load = useMemo<LocalLoad<Link>>(() => {
    if (rows === undefined || foldersLoad.status !== 'ready') return { status: 'loading' };
    const byFolderId = new Map(foldersLoad.value.map((folder) => [folder.id, folder]));
    return {
      status: 'ready',
      value: [...rows].sort(newestFirst).flatMap((row) => {
        const folder = byFolderId.get(row.folderId);
        return folder === undefined ? [] : [{ ...row, folder }];
      }),
    };
  }, [rows, foldersLoad]);

  const offered = useMemo(
    () =>
      foldersLoad.status === 'ready'
        ? folderToOffer(foldersLoad.value, rows ?? [], lastFolders?.[0]?.folderId, memberId)
        : undefined,
    [foldersLoad, rows, lastFolders, memberId],
  );

  /** Saves a new Link, its `details` without a problem (`detailProblems`), into the Folder. */
  const add = useCallback(
    (id: string, folderId: string, { address, title, note }: LinkDetails) =>
      upsertRow(
        'link',
        id,
        { folderId, address: address.trim(), title: textOrNone(title), note: textOrNone(note) },
        { creatorId: memberId, createdAt: new Date().toISOString(), savedHereInto: folderId },
      ),
    [memberId],
  );

  /**
   * Saves one detail as typed and resolves with it as saved; one with a problem is rejected as its
   * field error, unsaved.
   */
  const change = useCallback(
    async (id: string, field: keyof LinkDetails, typed: string): Promise<string> => {
      const code = detailProblems({ [field]: typed })[field];
      if (code !== undefined) {
        throw new ApiError(400, 'validation.failed', { errors: [{ field, code }] });
      }
      const value = field === 'address' ? typed.trim() : textOrNone(typed);
      await upsertRow('link', id, { [field]: value });
      return value ?? '';
    },
    [],
  );

  const move = useCallback(
    (id: string, folderId: string) => upsertRow('link', id, { folderId }),
    [],
  );
  const remove = useCallback((id: string) => deleteRow('link', id), []);

  return { load, folders, offered, add, change, move, remove };
}

export type Links = ReturnType<typeof useLinks>;
