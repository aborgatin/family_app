import type { TFunction } from 'i18next';
import { useMemo } from 'react';
import { useRowsWith } from '@/shared/sync';
import type { Link } from './useLinks';

/*
 * What the server keeps of a Link's page (spec #305, #308): the Kept page's own row, with its text,
 * read only where it is shown; and what the Link's row says of it, for lists.
 */

/** A picture of a post, or a video, which has its place there by its cover. */
export interface KeptMedia {
  kind: 'PICTURE' | 'VIDEO';
  /** The picture's or the cover's (`postPictureUrl`); `null` for a video without a cover. */
  pictureId: string | null;
  /** In pixels; `null` without a picture. */
  width: number | null;
  height: number | null;
}

/** A post of a Kept page: its text, never markup and maybe empty, then what it shows, in order. */
export interface KeptPost {
  text: string;
  media: KeptMedia[];
}

/** A Kept page as the screens show it. */
export interface KeptPage {
  author: string;
  posts: KeptPost[];
}

/** A Kept page as the local store keeps it (the fields the sync pull sends). */
interface KeptPageRow {
  id: string;
  linkId: string;
  author: string;
  /** In order. A `kind` this app doesn't know is left out. */
  parts: { kind: string; text: string; media?: MediaRow[] }[];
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
      author: row.author,
      posts: row.parts
        .filter(({ kind }) => kind === 'POST')
        .map(({ text, media = [] }) => ({
          text,
          media: media.filter(isKnown),
        })),
    };
  }, [rows]);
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

/** What there is to say of a page that isn't kept; of any other state, nothing. */
const STATES = {
  SAVING: { title: 'links.page.saving', row: 'links.page.rowSaving', retry: false },
  FAILED: { title: 'links.page.failed', row: 'links.page.rowFailed', retry: true },
} as const;
type KeepingState = (typeof STATES)[keyof typeof STATES];

const byName = new Map<string, KeepingState>(Object.entries(STATES));

/** How far keeping the page is, while there is no Kept page. */
export function keepingState(link: Link): KeepingState | undefined {
  return hasKeptPage(link) ? undefined : byName.get(link.pageState ?? '');
}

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
