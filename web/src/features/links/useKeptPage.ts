import type { TFunction } from 'i18next';
import { useMemo } from 'react';
import { useRowsWith } from '@/shared/sync';
import type { Link } from './useLinks';

/*
 * What the server keeps of a Link's page (spec #305, #308): the Kept page's own row, with its text,
 * read only where it is shown; and what the Link's row says of it, for lists.
 */

/** A post of a Kept page: text only, never markup. */
export interface KeptPost {
  text: string;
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
  /** In order. A `kind` this app doesn't know is left out. */
  parts: { kind: string; text: string }[];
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
      posts: row.parts.filter(({ kind }) => kind === 'POST').map(({ text }) => ({ text })),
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

/** What the Link's row says of its page: how many posts a thread has, or how far keeping it is. */
export function keptPageMark(link: Link, t: TFunction): string | undefined {
  const count = link.keptPosts ?? 0;
  if (count > 1) return t('links.page.posts', { count });
  const state = keepingState(link);
  return state && t(state.row);
}
