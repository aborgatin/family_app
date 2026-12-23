import { useCallback, useMemo } from 'react';
import { useSession } from '@/features/auth';
import { ApiError } from '@/shared/api';
import { byId, deleteRow, upsertRow, useRows, type LocalLoad } from '@/shared/sync';
import { isTooLong, trimmedOrNone } from '@/shared/text';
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
  /** The title and picture of the page, which the server reads later; none until then. */
  pageTitle?: string | null;
  pictureId?: string | null;
  creatorId: string;
  /** ISO-8601: the server's moment, this device's until its copy arrives. */
  createdAt: string;
  /** The Version the pull sent it with; none on a Link saved here until the pull brings it. */
  version?: number;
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
    ...(isTooLong(title.trim(), MAX_TITLE) && { title: 'too_long' }),
    ...(isTooLong(note.trim(), MAX_NOTE) && { note: 'too_long' }),
  };
}

/** Links are created with an id the client generates (S3). */
export function newLinkId(): string {
  return crypto.randomUUID();
}

/** The title shown: the Members' own, without one the page's (the server's `SavedLink`). */
export function shownTitle(link: Pick<LinkRow, 'title' | 'pageTitle'>): string | null {
  return link.title ?? link.pageTitle ?? null;
}

/** What a Link's row is called: the title shown, else its note, else its address. */
export function shownName(link: Pick<LinkRow, 'title' | 'pageTitle' | 'note' | 'address'>): string {
  return shownTitle(link) ?? link.note ?? link.address;
}

/** Newest first; those the server hasn't seen yet before the others, whatever this device's clock. */
function newestFirst(a: LinkRow, b: LinkRow): number {
  return (
    Number(b.version === undefined) - Number(a.version === undefined) ||
    Date.parse(b.createdAt) - Date.parse(a.createdAt) ||
    byId(a, b)
  );
}

/**
 * The Folder to offer first for a new Link: the one this Member last saved a Link into themselves
 * (`lastFolderId`); if they don't see it any more, their own «Моё», else the first Folder shown.
 * `null` without any Folder.
 */
function folderToOffer(
  folders: readonly ShownFolder[],
  lastFolderId: string | undefined,
  memberId: string | undefined,
): ShownFolder | null {
  return (
    folders.find(({ id }) => id === lastFolderId) ??
    folders.find(({ starting, ownerId }) => starting === true && ownerId === memberId) ??
    folders[0] ??
    null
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

/** The Links whose title shown, note or address contains `text`, ignoring case and ё/е. */
export function findLinks(links: readonly Link[], text: string): Link[] {
  const wanted = searched(text.trim());
  return links.filter((link) =>
    [shownTitle(link), link.note, link.address].some(
      (field) => field !== null && searched(field).includes(wanted),
    ),
  );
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

  /** `undefined` until the Folders and the last one are read. */
  const offered = useMemo(
    () =>
      foldersLoad.status === 'ready' && lastFolders !== undefined
        ? folderToOffer(foldersLoad.value, lastFolders[0]?.folderId, memberId)
        : undefined,
    [foldersLoad, lastFolders, memberId],
  );

  /**
   * Saves a new Link, its `details` without a problem (`detailProblems`), into the Folder, which is
   * then the one used last, as the server will record: also once the Link is deleted.
   */
  const add = useCallback(
    (id: string, folderId: string, { address, title, note }: LinkDetails) =>
      upsertRow(
        'link',
        id,
        {
          folderId,
          address: address.trim(),
          title: trimmedOrNone(title),
          note: trimmedOrNone(note),
        },
        { creatorId: memberId, createdAt: new Date().toISOString() },
        { table: 'last_folder', fields: { folderId } },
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
      const value = field === 'address' ? typed.trim() : trimmedOrNone(typed);
      // The preview was the old address's: the server drops it too, and reads the new page.
      const local = field === 'address' ? { pageTitle: null, pictureId: null } : undefined;
      await upsertRow('link', id, { [field]: value }, local);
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
