import type { TFunction } from 'i18next';
import { useCallback, useMemo } from 'react';
import { useSession } from '@/features/auth';
import { ApiError, type UploadOptions } from '@/shared/api';
import { ingredientKey } from '@/shared/ingredientNames';
import { byId, deleteRow, onServer, upsertRow, useRows, type LocalLoad } from '@/shared/sync';
import { isTooLong, trimmedOrNone } from '@/shared/text';
import { descriptionLine } from './descriptionLine';
import { addressProblem, fullAddress } from './linkAddress';
import { useFolders, type ShownFolder } from './useFolders';
import { canGetVideo, useHasDownloader } from './useDownloads';
import { requestKeptPage } from './keptPagesApi';
import type { KeptPageKeys } from './useKeptPage';
import { requestDownload, uploadVideo } from './videosApi';

const MAX_TITLE = 300;
const MAX_NOTE = 4000;
const MAX_DESCRIPTION = 4000;

/** A Link as the local store keeps it (the fields the sync pull sends). */
interface LinkRow {
  id: string;
  folderId: string;
  /** `null` for a video saved from the phone, which came from no page. */
  address: string | null;
  title: string | null;
  note: string | null;
  /** The Members' own; none on a row pulled by an app from before it. */
  description?: string | null;
  /** The page's texts and picture, which the server reads later; none until then. */
  pageTitle?: string | null;
  pageDescription?: string | null;
  pictureId?: string | null;
  /** The Link's kept video and its size in bytes: uploaded (`addWithVideo`), or got by the server. */
  videoId?: string | null;
  videoSize?: number | null;
  /** How far the server is with getting the video (`downloadState`); none once it is kept. */
  videoState?: string | null;
  /** Whether the server can read the address's page to keep it; only the server knows. */
  pageReadable?: boolean;
  /** How keeping the page goes, or getting it again (`keepingState`); none once it is kept. */
  pageState?: string | null;
  /** What there is in the Link's Kept page (`useKeptPage`); none without one. */
  keptPosts?: number | null;
  keptPictures?: number | null;
  keptIncomplete?: boolean | null;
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

/** What a Member writes about a Link and may change later, as typed. */
export interface LinkTexts {
  title: string;
  note: string;
}

/** What a Member may change on a Link's screen, as typed. */
export interface EditedTexts extends LinkTexts {
  /** The server fills it in for a new Link. */
  description: string;
}

/** What a Member writes to save a Link, as typed; its address never changes afterwards. */
export interface LinkDetails extends LinkTexts {
  address: string;
}

type DetailCode = 'required' | 'address.invalid' | 'too_long';

/** What is wrong with the details as typed: field → error code; empty when they can be saved. */
export function detailProblems(
  details: Partial<LinkDetails & EditedTexts>,
): Partial<Record<keyof LinkDetails | keyof EditedTexts, DetailCode>> {
  const { address, title = '', note = '', description = '' } = details;
  const problem = address === undefined ? undefined : addressProblem(address);
  return {
    ...(problem !== undefined && { address: problem }),
    ...(isTooLong(title.trim(), MAX_TITLE) && { title: 'too_long' }),
    ...(isTooLong(note.trim(), MAX_NOTE) && { note: 'too_long' }),
    ...(isTooLong(description.trim(), MAX_DESCRIPTION) && { description: 'too_long' }),
  };
}

/** Links are created with an id the client generates (S3). */
export function newLinkId(): string {
  return crypto.randomUUID();
}

/**
 * The title shown: the Members' own, without one the page's, or «Видео» for a video without an
 * address (the server's `SavedLink`).
 */
export function shownTitle(
  link: Pick<LinkRow, 'title' | 'pageTitle' | 'address'>,
  t: TFunction,
): string | null {
  return link.title ?? link.pageTitle ?? (link.address === null ? t('links.video.label') : null);
}

/** The description shown: the Members' own, without one the page's (the server's `SavedLink`). */
export function shownDescription(link: LinkRow): string | null {
  return shownText(link, 'description');
}

/**
 * What a row shows of the description: how it goes on after the title while both are the page's,
 * since the page's description repeats its title; one with a Member's own text from its start.
 */
export function rowDescription(link: LinkRow): string | null {
  const shown = shownDescription(link);
  const fromPage = link.title === null && (link.description ?? null) === null;
  return shown !== null && fromPage ? descriptionLine(link.pageTitle ?? null, shown) : shown;
}

/** The text a field of the Link's screen holds: the Members' own, without one the page's. */
export function shownText(link: LinkRow, field: keyof EditedTexts): string | null {
  return link[field] ?? pageText(link, field);
}

/** What the page says where a Member may write their own text; `null` for nothing, or a note. */
function pageText(
  link: Pick<LinkRow, 'pageTitle' | 'pageDescription'>,
  field: keyof EditedTexts,
): string | null {
  if (field === 'note') return null;
  return (field === 'title' ? link.pageTitle : link.pageDescription) ?? null;
}

/** What a Link's row is called: the title shown, else its note, else its address. */
export function shownName(
  link: Pick<LinkRow, 'title' | 'pageTitle' | 'note' | 'address'>,
  t: TFunction,
): string {
  return shownTitle(link, t) ?? link.note ?? link.address ?? '';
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

/**
 * The Links whose title or description shown, note or address, or whose Kept page's author or a text
 * of it, contains `text`, compared as names are (ignoring case and ё/е), as the server's
 * `LinkQueries.search` does (`cases/linkSearch.json`).
 */
export function findLinks(
  links: readonly Link[],
  keptPages: KeptPageKeys,
  text: string,
  t: TFunction,
): Link[] {
  const wanted = ingredientKey(text);
  return links.filter(
    (link) =>
      [shownTitle(link, t), shownDescription(link), link.note, link.address].some(
        (field) => field !== null && ingredientKey(field).includes(wanted),
      ) || keptPages.get(link.id)?.some((key) => key.includes(wanted)),
  );
}

/**
 * Every Link the Member sees, newest first, each with its Folder, the Folders themselves
 * (`useFolders`), and the ways to change Links: the only data access for them. It reads the local
 * store and writes through the Outbox (S4), so it works the same offline. `downloads`: the server
 * gets videos itself; without that only a Link whose video it gets even so has a
 * `videoState`.
 */
export function useLinks() {
  const memberId = useSession().session.member?.id;
  const folders = useFolders();
  const rows = useRows('link') as unknown as LinkRow[] | undefined;
  const lastFolders = useRows('last_folder') as { id: string; folderId: string }[] | undefined;
  const foldersLoad = folders.load;
  const downloads = useHasDownloader();

  const load = useMemo<LocalLoad<Link>>(() => {
    if (rows === undefined || foldersLoad.status !== 'ready') return { status: 'loading' };
    const byFolderId = new Map(foldersLoad.value.map((folder) => [folder.id, folder]));
    return {
      status: 'ready',
      value: [...rows].sort(newestFirst).flatMap((row) => {
        const folder = byFolderId.get(row.folderId);
        return folder === undefined
          ? []
          : [{ ...row, videoState: canGetVideo(row, downloads) ? row.videoState : null, folder }];
      }),
    };
  }, [rows, foldersLoad, downloads]);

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
          address: fullAddress(address),
          title: trimmedOrNone(title),
          note: trimmedOrNone(note),
        },
        { creatorId: memberId, createdAt: new Date().toISOString() },
        { table: 'last_folder', fields: { folderId } },
      ),
    [memberId],
  );

  /**
   * Saves one text as typed and resolves with the one then shown. A title or description left
   * empty, or equal to the page's, is none of the Members' own, so the page's shows (as the
   * server's `SavedLink.ownText`). A text with a problem is rejected as its field error, unsaved.
   */
  const change = useCallback(
    async (link: Link, field: keyof EditedTexts, typed: string): Promise<string> => {
      const code = detailProblems({ [field]: typed })[field];
      if (code !== undefined) {
        throw new ApiError(400, 'validation.failed', { errors: [{ field, code }] });
      }
      const page = pageText(link, field);
      const value = trimmedOrNone(typed);
      const own = value === page ? null : value;
      await upsertRow('link', link.id, { [field]: own });
      return own ?? page ?? '';
    },
    [],
  );

  /** Uploads a video as a new Link into the Folder. */
  const addWithVideo = useCallback(
    (
      id: string,
      folderId: string,
      { title, note }: LinkTexts,
      file: File,
      options: UploadOptions,
    ) =>
      onServer(() =>
        uploadVideo(
          { linkId: id, folderId, title: trimmedOrNone(title), note: trimmedOrNone(note) },
          file,
          options,
        ),
      ),
    [],
  );
  /** Has the server get the Link's video from its source. */
  const askForVideo = useCallback((id: string) => onServer(() => requestDownload(id)), []);
  /** Has the server read the Link's page, or read it again, to keep it. */
  const askForPage = useCallback((id: string) => onServer(() => requestKeptPage(id)), []);
  /** Deletes the Link's Kept page only, for every Member; the Link then says nothing of one. */
  const removePage = useCallback(
    (id: string, pageId: string) =>
      deleteRow('kept_page', pageId, {
        records: {
          table: 'link',
          id,
          fields: { pageState: null, keptPosts: null, keptPictures: null, keptIncomplete: null },
        },
      }),
    [],
  );
  /** Deletes the video only; the Link, which must have an address, stays. */
  const removeVideo = useCallback(
    (id: string) => upsertRow('link', id, { videoId: null }, { videoSize: null }),
    [],
  );

  const move = useCallback(
    (id: string, folderId: string) => upsertRow('link', id, { folderId }),
    [],
  );
  const remove = useCallback((id: string) => deleteRow('link', id), []);

  return {
    load,
    folders,
    offered,
    add,
    addWithVideo,
    askForVideo,
    askForPage,
    removePage,
    downloads,
    removeVideo,
    change,
    move,
    remove,
  };
}

export type Links = ReturnType<typeof useLinks>;
