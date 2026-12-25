import type { TFunction } from 'i18next';
import { useCallback, useMemo, useState } from 'react';
import { deviceValue } from '@/shared/deviceStorage';
import { ingredientKey } from '@/shared/ingredientNames';
import { usePulledRows, useRows, useRowsWith, type Row } from '@/shared/sync';
import { keepsArticles } from './keptPagesApi';
import { mayHaveArticle } from './linkAddress';
import { useAsking } from './useAsking';
import type { Link, Links } from './useLinks';
import { useServerOffer } from './useServerOffer';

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

/** A part of an article; a picture's `text` is its caption, and `media` is it alone. */
export interface ArticlePart extends KeptPost {
  kind: 'HEADING' | 'PARAGRAPH' | 'PICTURE';
}

/** A Kept page as the screens show it: a post or thread, or an article, which has no posts. */
export interface KeptPage {
  id: string;
  author: string;
  posts: KeptPost[];
  /** In order, its title first; none of a post. */
  article: ArticlePart[];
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

function isOfArticle(part: KeptPost & { kind: string }): part is ArticlePart {
  return part.kind === 'HEADING' || part.kind === 'PARAGRAPH' || part.kind === 'PICTURE';
}

/** The Link's Kept page: `null` without one, `undefined` until the local store is read. */
export function useKeptPage(linkId: string): KeptPage | null | undefined {
  const rows = useRowsWith('kept_page', 'linkId', linkId) as unknown as KeptPageRow[] | undefined;
  return useMemo(() => {
    if (rows === undefined) return undefined;
    const [row] = rows;
    if (row === undefined) return null;
    const parts = row.parts.map(({ kind, text = '', media = [] }) => ({
      kind,
      text,
      media: media.filter(isKnown),
    }));
    return {
      id: row.id,
      author: row.author,
      posts: parts.filter(({ kind }) => kind === 'POST'),
      article: parts.filter(isOfArticle),
    };
  }, [rows]);
}

/** The ids of the Kept page's pictures, without its videos' covers. */
export function picturesOf({ posts, article }: KeptPage): string[] {
  return [...posts, ...article].flatMap(({ media }) =>
    media.flatMap(({ kind, pictureId }) => (kind === 'PICTURE' ? (pictureId ?? []) : [])),
  );
}

/** By a Link's id, what the search looks through in its Kept page, each text as `ingredientKey`. */
export type KeptPageKeys = ReadonlyMap<string, readonly string[]>;

const NONE: Row[] = [];

/**
 * The author and the texts of every Kept page, for `findLinks`; `undefined` until the local store
 * is read, none if it can't be: the search then goes by the Links alone. They may be megabytes, so
 * mount it only while there is a search: the texts are read and made keys once then, not at every
 * letter typed.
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

/**
 * Whether what the Link has or may have is an article, not a post: by the site, as the server does,
 * and a kept one by having no posts (its `KeptSummary`).
 */
export function isArticle(link: Link): boolean {
  return hasKeptPage(link) ? link.keptPosts === 0 : mayHaveArticle(link.address);
}

/** «olga.hike · 25 постов»; a single post's author alone, and an article's. */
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
 * any other state, nothing. An article (#319) has words of its own for some.
 */
const STATES = {
  SAVING: {
    title: 'links.page.saving',
    row: 'links.page.rowSaving',
    retry: false,
    again: 'links.page.saving',
    article: {
      title: 'links.article.saving',
      row: 'links.article.rowSaving',
      again: 'links.article.saving',
    },
  },
  WAITING_FOR_HOME: {
    title: 'links.page.waitingForHome',
    row: 'links.page.rowWaitingForHome',
    retry: false,
    again: 'links.page.waitingForHome',
    article: {
      title: 'links.article.waitingForHome',
      row: 'links.article.rowWaitingForHome',
      again: 'links.article.waitingForHome',
    },
  },
  FAILED: {
    title: 'links.page.failed',
    row: 'links.page.rowFailed',
    retry: true,
    again: 'links.page.againFailed',
    article: { row: 'links.article.rowFailed' },
  },
} as const;
type OwnState = (typeof STATES)[keyof typeof STATES];

const byName = new Map<string, OwnState>(Object.entries(STATES));

function stateOf(link: Link) {
  const state = byName.get(link.pageState ?? '');
  return state && { ...state, ...(isArticle(link) && state.article) };
}

/** How far keeping the page is, while there is no Kept page. */
export function keepingState(link: Link) {
  return hasKeptPage(link) ? undefined : stateOf(link);
}

/** What stands under a Kept page of getting it again («Скачать заново»): under way, later, or failed. */
export function gettingAgainMessage(link: Link, t: TFunction) {
  const state = stateOf(link);
  return state && { text: t(state.again), announce: true };
}

/** Whether «⋯» offers to get the post: the server can, and never tried, or it was deleted. */
export function canAskForPage(link: Link): boolean {
  return link.pageReadable === true && !hasKeptPage(link) && typeof link.pageState !== 'string';
}

const storedArticles = deviceValue('family-app.link-articles');

/** Whether the server has the trial of keeping articles on. */
function useKeepsArticles(): boolean {
  return useServerOffer(storedArticles, keepsArticles);
}

/**
 * Whether «⋯» offers to keep the article («Сохранить текст»): none is there or on its way, and the
 * trial is on. One that wasn't found or failed may be tried again.
 */
export function canAskForArticle(link: Link, articles: boolean): boolean {
  return (
    articles &&
    link.version !== undefined &&
    isArticle(link) &&
    !hasKeptPage(link) &&
    !isUnderWay(link)
  );
}

/**
 * Whether the server takes asking again for what the Link has or failed to get: a post it can read,
 * or an article while the trial is on. Of YouTube it takes neither.
 */
export function canAskAgain(link: Link, articles: boolean): boolean {
  return link.pageReadable === true || (articles && mayHaveArticle(link.address));
}

function isUnderWay({ pageState }: Link): boolean {
  return pageState === 'SAVING' || pageState === 'WAITING_FOR_HOME';
}

/**
 * Asks for the Link's page to be kept, or got again; `failure` is why asking didn't work.
 * `noArticle`: the page the server read since this screen was opened has none, which the next visit
 * doesn't say again. `articles`: whether the server takes asking for an article.
 */
export function useAskForPage(link: Link, askForPage: Links['askForPage']) {
  const { id, version, pageState } = link;
  const articles = useKeepsArticles();
  const [awaited, setAwaited] = useState(isUnderWay(link));
  if (!awaited && isUnderWay(link)) setAwaited(true);
  /** The Link as it was when asked last: its answer may be there with the very next pull. */
  const [askedAt, setAskedAt] = useState<number>();
  const send = useCallback(async () => {
    await askForPage(id);
    setAskedAt(version);
  }, [id, version, askForPage]);
  const asking = useAsking(
    send,
    isArticle(link) ? 'links.article.needsInternet' : 'links.page.needsInternet',
  );
  const answered = awaited || (askedAt !== undefined && askedAt !== version);
  const noArticle = answered && pageState === 'NOTHING' && isArticle(link);
  return { ...asking, noArticle, articles };
}

export type AskingForPage = ReturnType<typeof useAskForPage>;

/**
 * What the Link's row says of its page: that it is an article, how many posts a thread has, how many
 * pictures a single post, or how far keeping it is.
 */
export function keptPageMark(link: Link, t: TFunction): string | undefined {
  if (hasKeptPage(link) && isArticle(link)) return t('links.article.kept');
  const count = link.keptPosts ?? 0;
  if (count > 1) return t('links.page.posts', { count });
  const pictures = link.keptPictures ?? 0;
  if (pictures > 0) return t('links.page.pictures', { count: pictures });
  const state = keepingState(link);
  return state && t(state.row);
}
