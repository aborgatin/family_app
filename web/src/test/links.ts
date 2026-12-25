import { screen, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { anna, fixtureId } from './fixtures';
import { listIconOf, visibilityBadgeOf } from './listIcon';
import { server } from './server';
import { syncServer } from './syncServer';

/*
 * The «Ссылки» fakes (spec #235): `folder`, `link`, `folder_pin`, `folder_mute` and `last_folder`
 * rows as the pull sends them, and what the screens show.
 */

/**
 * The `n`th Folder of a test: a Shared one of Anna's without an icon of its own, unless `fields`
 * say otherwise.
 */
export function folderRow(n: number, name: string, fields: Record<string, unknown> = {}) {
  return {
    id: fixtureId('f01de000', n),
    name,
    visibility: 'SHARED',
    ownerId: anna.id,
    starting: false,
    icon: null as string | null,
    iconColor: null as string | null,
    createdAt: '2026-12-01T10:00:00Z',
    ...fields,
  };
}

/** Anna's Private Folder «Моё», which the server made for her. */
export const annasFolder = folderRow(99, 'Моё', { visibility: 'PRIVATE', starting: true });

/**
 * The `n`th Link of a test, saved by Anna on the `n`th of December, address only unless `fields`
 * add more.
 */
export function linkRow(
  n: number,
  folderId: string,
  address: string,
  fields: Record<string, unknown> = {},
) {
  return {
    id: fixtureId('11c00000', n),
    folderId,
    address,
    title: null as string | null,
    note: null as string | null,
    description: null as string | null,
    pageTitle: null as string | null,
    pageDescription: null as string | null,
    pictureId: null as string | null,
    videoId: null as string | null,
    videoSize: null as number | null,
    videoState: null as string | null,
    pageReadable: false,
    pageState: null as string | null,
    keptPosts: null as number | null,
    keptPictures: null as number | null,
    keptIncomplete: null as boolean | null,
    creatorId: anna.id,
    createdAt: `2026-12-${String(n).padStart(2, '0')}T10:00:00Z`,
    ...fields,
  };
}

/** A post of a Kept page, its text alone or with what it shows (#310). */
export type KeptPostSeed = string | { text: string; media: KeptMediaRow[] };
interface KeptMediaRow {
  kind: string;
  pictureId: string | null;
  width: number | null;
  height: number | null;
  /** Of the one video the Link has, or may have (#314). */
  linkVideo?: boolean;
}

/** A picture of a post, or by `kind` a video's cover, three by two unless said. */
export function keptPicture(
  pictureId: string | null,
  { kind = 'PICTURE', width = 300, height = 200 } = {},
): KeptMediaRow {
  return pictureId === null
    ? { kind, pictureId, width: null, height: null }
    : { kind, pictureId, width, height };
}

/**
 * What the server keeps of a Link's page (#308): the Kept page's own row, for `kept_page`, and what
 * the Link then says of it, for its own.
 */
export function keptPage(link: { id: string }, author: string, posts: KeptPostSeed[]) {
  const parts = posts.map((post) => ({
    kind: 'POST',
    // As the server sends it: `media` only of a post that has some.
    ...(typeof post === 'string' ? { text: post } : post),
  }));
  const media = posts.flatMap((post) => (typeof post === 'string' ? [] : post.media));
  return {
    page: {
      id: link.id.replace(/^......../, '9a9e0000'),
      linkId: link.id,
      author,
      parts,
    },
    summary: {
      pageState: null,
      keptPosts: posts.length,
      keptPictures: media.filter(({ kind }) => kind === 'PICTURE').length,
      keptIncomplete: false,
    },
  };
}

/** A part of a kept article: a heading, a paragraph, or a picture with its caption (#319). */
export interface ArticlePartSeed {
  kind: 'HEADING' | 'PARAGRAPH' | 'PICTURE';
  text: string;
  media?: KeptMediaRow[];
}

/** `keptPage` of an article, which has no posts (#319). */
export function keptArticle(link: { id: string }, author: string, parts: ArticlePartSeed[]) {
  const { page, summary } = keptPage(link, author, []);
  return {
    page: { ...page, parts },
    summary: { ...summary, keptPictures: parts.filter(({ kind }) => kind === 'PICTURE').length },
  };
}

/** Whether the server has the trial of keeping articles on (#319). */
export function keepsArticles(articles = true): void {
  server.use(http.get('/api/links/kept-pages', () => HttpResponse.json({ articles })));
}

/** The server has the Link with this `keptPage`; `fields`: more of the Link's row. */
export function seedKeptPage(
  link: ReturnType<typeof linkRow>,
  author: string,
  posts: KeptPostSeed[],
  fields: Record<string, unknown> = {},
) {
  const { page, summary } = keptPage(link, author, posts);
  syncServer.seed('link', [{ ...link, ...summary, ...fields }]);
  syncServer.seed('kept_page', [page]);
  return page;
}

/**
 * The server takes what a Member asks it to get for a Link, at `path`: the Links asked for. Each
 * then changes by `change` of its row, for the next pull.
 */
export function takesAsking(
  path: string,
  change: (row: Record<string, unknown> | undefined) => Record<string, unknown>,
): string[] {
  const asked: string[] = [];
  server.use(
    http.post<never, { linkId: string }>(path, async ({ request }) => {
      const { linkId } = await request.json();
      asked.push(linkId);
      syncServer.change('link', linkId, change(syncServer.row('link', linkId)));
      return new HttpResponse(null, { status: 204 });
    }),
  );
  return asked;
}

/** `takesAsking` for the Links' pages, each being kept, or got again, since. */
export function asksForPages(): string[] {
  return takesAsking('/api/links/kept-pages', () => ({ pageState: 'SAVING' }));
}

/** The `n`th Pin of a Folder (only the Member's own ever arrive). */
export function folderPinRow(n: number, folderId: string) {
  return { id: fixtureId('f919e000', n), folderId };
}

/** The `n`th Mute of a Folder (only the Member's own ever arrive). */
export function folderMuteRow(n: number, folderId: string) {
  return { id: fixtureId('f30e7000', n), folderId };
}

/** The Folder Anna used last, as the server knows it. */
export function lastFolderRow(folderId: string) {
  return { id: fixtureId('1a57f000', 1), folderId };
}

/**
 * The rows of the section `name`, top to bottom, as «icon+badge · text»: the icon's picture and
 * colour, the Visibility badge, then the name, the Visibility VoiceOver reads and the Link count.
 */
export function folderRows(name: string): string[] {
  return within(screen.getByRole('region', { name }))
    .queryAllByRole('link')
    .map((row) => `${listIconOf(row)}+${visibilityBadgeOf(row)} · ${row.textContent}`);
}

/**
 * The page's own picture on show in `element` (a Link's row): its address, `undefined` while the
 * source's icon shows instead. A picture nothing drew yet is there, unseen.
 */
export function pagePictureIn(element: HTMLElement): string | undefined {
  const picture = element.querySelector('img');
  return picture !== null && picture.style.visibility !== 'hidden'
    ? new URL(picture.src).pathname
    : undefined;
}

/**
 * The Link rows of the section `name`, top to bottom, as «source · title | description | second
 * line», without the description when there is none; none while it isn't there.
 */
export function linkRows(name: string): string[] {
  const section = screen.queryByRole('region', { name });
  if (section === null) return [];
  return within(section)
    .queryAllByRole('link')
    .map((row) => {
      const source = row.querySelector<HTMLElement>('[data-source]')?.dataset.source ?? 'none';
      const lines = [...row.querySelectorAll('.truncate')].map((line) => line.textContent);
      return `${source} · ${lines.join(' | ')}`;
    });
}
