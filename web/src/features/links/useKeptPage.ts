import type { TFunction } from 'i18next';
import { useCallback, useMemo } from 'react';
import { ingredientKey } from '@/shared/ingredientNames';
import { usePulledRows, useRows, useRowsWith, type Row } from '@/shared/sync';
import { useAsking } from './useAsking';
import type { Link, Links } from './useLinks';

/*
 * What the server keeps of a Link's page (spec #305, #308): the Kept page's own row, with its text,
 * read only where it is shown or searched; and what the Link's row says of it, for lists.
 */

/** A picture of a post, or a video, which has its place there by its cover. */
export interface KeptMedia {
  kind: 'PICTURE' | 'VIDEO';
  /** The picture's or the cover's (`postPictureUrl`); `null` for a video without a cover. */
  pictureId: string | null;
  /** In pixels; `null` without a picture. */
  width: number | null;
  height: number | null;
  /** It is the one video the Link has, when it has any (`Link.videoId`). */
  linkVideo?: boolean;
}

/** A post of a Kept page: its text, never markup and maybe empty, then what it shows, in order. */
export interface KeptPost {
  text: string;
  media: KeptMedia[];
}

/** A Kept page as the screens show it. */
export interface KeptPage {
  id: string;
  author: string;
  posts: KeptPost[];
}

/** A Kept page as the local store keeps it (the fields the sync pull sends). */
interface KeptPageRow {
  id: string;
  linkId: string;
  author: string;
  /** In order. A `kind` this app doesn't know isn't shown, and may have no text. */
  parts: { kind: string; text?: string; media?: MediaRow[] }[];
}
/** A `kind` this app doesn't know is left out too. */
type MediaRow = Omit<KeptMedia, 'kind'> & { kind: string };

function isKnown(media: MediaRow): media is KeptMedia {
  return media.kind === 'PICTURE' || media.kind === 'VIDEO';
}

/** The Link's Kept page: `null` without one, `undefined` until the local store is read. */
export function useKeptPage(linkId: string): KeptPage | null | undefined {
  const rows = useRowsWith('kept_page', 'linkId', linkId) as unknown as KeptPageRow[] | undefined;
  return useMemo(() => {
    if (rows === undefined) return undefined;
    const [row] = rows;
    if (row === undefined) return null;
    return {
      id: row.id,
      author: row.author,
      posts: row.parts
        .filter(({ kind }) => kind === 'POST')
        .map(({ text = '', media = [] }) => ({ text, media: media.filter(isKnown) })),
    };
  }, [rows]);
}

/** By a Link's id, what the search looks through in its Kept page, each text as `ingredientKey`. */
export type KeptPageKeys = ReadonlyMap<string, readonly string[]>;

const NONE: Row[] = [];

/**
 * The author and the texts of every Kept page, for `findLinks`; `undefined` until the local store
 * is read, none if it can't be: the search then goes by the Links alone. They may be megabytes, so mount it only while there is a search: the texts are read and
 * made keys once then, not at every letter typed.
 */
export function useKeptPageKeys(): KeptPageKeys | undefined {
  const rows = useRows('kept_page', NONE) as unknown as KeptPageRow[] | undefined;
  return useMemo(
    () =>
      rows &&
      new Map(
        rows.map(({ linkId, author, parts }) => [
          linkId,
          [author, ...parts.map(({ text = '' }) => text)].map(ingredientKey),
        ]),
      ),
    [rows],
  );
}

/**
 * The ids of the pictures of every Kept page the Member sees, videos' covers too; `undefined` until
 * a pull has brought the Kept pages.
 */
export function useKeptPictureIds(): ReadonlySet<string> | undefined {
  const rows = usePulledRows('kept_page') as unknown as KeptPageRow[] | undefined;
  return useMemo(
    () =>
      rows &&
      new Set(
        rows.flatMap(({ parts }) =>
          parts.flatMap(({ media = [] }) => media.flatMap(({ pictureId }) => pictureId ?? [])),
        ),
      ),
    [rows],
  );
}

/** Whether the Link has a Kept page, by its own row. */
export function hasKeptPage({ keptPosts }: Link): boolean {
  return typeof keptPosts === 'number';
}

/** «olga.hike · 25 постов»; a single post's author alone. */
export function keptPageHeading({ author, posts }: KeptPage, t: TFunction): string {
  return posts.length > 1
    ? `${author} · ${t('links.page.posts', { count: posts.length })}`
    : author;
}

/** What stands under the Kept page, wherever it is shown: whether it was kept only in part. */
export function keptPageMessages({ keptIncomplete }: Link, t: TFunction) {
  return [keptIncomplete === true && { text: t('links.page.incomplete') }];
}

/**
 * What there is to say of a page that isn't kept, and under one that is, of getting it `again`; of
 * any other state, nothing.
 */
const STATES = {
  SAVING: {
    title: 'links.page.saving',
    row: 'links.page.rowSaving',
    retry: false,
    again: 'links.page.saving',
  },
  WAITING_FOR_HOME: {
    title: 'links.page.waitingForHome',
    row: 'links.page.rowWaitingForHome',
    retry: false,
    again: 'links.page.waitingForHome',
  },
  FAILED: {
    title: 'links.page.failed',
    row: 'links.page.rowFailed',
    retry: true,
    again: 'links.page.againFailed',
  },
} as const;
type KeepingState = (typeof STATES)[keyof typeof STATES];

const byName = new Map<string, KeepingState>(Object.entries(STATES));

/** How far keeping the page is, while there is no Kept page. */
export function keepingState(link: Link): KeepingState | undefined {
  return hasKeptPage(link) ? undefined : byName.get(link.pageState ?? '');
}

/** What stands under a Kept page of getting it again («Скачать заново»): under way, later, or failed. */
export function gettingAgainMessage({ pageState }: Link, t: TFunction) {
  const state = byName.get(pageState ?? '');
  return state && { text: t(state.again), announce: true };
}

/** Whether «⋯» offers to get the post: the server can, and never tried, or it was deleted. */
export function canAskForPage(link: Link): boolean {
  return link.pageReadable === true && !hasKeptPage(link) && typeof link.pageState !== 'string';
}

/** Asks for the Link's page to be kept, or got again; `failure` is why asking didn't work. */
export function useAskForPage({ id }: Link, askForPage: Links['askForPage']) {
  return useAsking(
    useCallback(() => askForPage(id), [id, askForPage]),
    'links.page.needsInternet',
  );
}

export type AskingForPage = ReturnType<typeof useAskForPage>;

/**
 * What the Link's row says of its page: how many posts a thread has, how many pictures a single
 * post, or how far keeping it is.
 */
export function keptPageMark(link: Link, t: TFunction): string | undefined {
  const count = link.keptPosts ?? 0;
  if (count > 1) return t('links.page.posts', { count });
  const pictures = link.keptPictures ?? 0;
  if (pictures > 0) return t('links.page.pictures', { count: pictures });
  const state = keepingState(link);
  return state && t(state.row);
}
