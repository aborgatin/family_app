import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { ActionSheet, NavMenu, type NavMenuItem } from '@/shared/ui';
import { canAskForVideo, type AskingForVideo } from './useDownloads';
import {
  canAskAgain,
  canAskForArticle,
  canAskForPage,
  type AskingForPage,
  type KeptPage,
} from './useKeptPage';
import type { Link, Links } from './useLinks';

interface LinkMenuProps {
  link: Link;
  links: Links;
  /** The Link's Kept page, as `useKeptPage` gives it. */
  page: KeptPage | null | undefined;
  askingForVideo: AskingForVideo;
  askingForPage: AskingForPage;
  /** Whether the server keeps articles (`useKeepsArticles`). */
  articles: boolean;
}

/**
 * «⋯» of a Link: «Скачать», for its video and its post, whichever the server never tried (a Threads
 * video comes with its post, `canAskForVideo`); «Сохранить текст» for an article, and with a Kept page
 * «Скачать заново», both while the server takes that; «Удалить сохранённое», which asks. Not there
 * without an entry. How asking goes stands where the video and the post do (`VideoDownload`,
 * `KeptPageSection`).
 */
export function LinkMenu({
  link,
  links,
  page,
  askingForVideo,
  askingForPage,
  articles,
}: LinkMenuProps) {
  const { t } = useTranslation();
  /** The Kept page the question is about: one that comes after it went isn't asked about. */
  const [deleting, setDeleting] = useState<string>();
  const video = canAskForVideo(link, links.downloads);
  const post = canAskForPage(link);
  const kept = page ?? undefined;

  /** The post only once the video was taken, so that a missing connection is told once. */
  async function download() {
    askingForPage.forget();
    if (video && !(await askingForVideo.ask())) return;
    if (post) await askingForPage.ask();
  }

  const items: NavMenuItem[] = [
    ...(video || post ? [{ label: t('links.download'), onSelect: () => void download() }] : []),
    ...(canAskForArticle(link, articles)
      ? [{ label: t('links.article.save'), onSelect: () => void askingForPage.ask() }]
      : []),
    ...(kept !== undefined && canAskAgain(link, articles)
      ? [{ label: t('links.page.again'), onSelect: () => void askingForPage.ask() }]
      : []),
    ...(kept !== undefined
      ? [
          {
            label: t('links.page.delete'),
            destructive: true,
            onSelect: () => {
              setDeleting(kept.id);
            },
          },
        ]
      : []),
  ];
  if (items.length === 0) return null;
  return (
    <>
      <NavMenu label={t('ui.more')} items={items} />
      {kept !== undefined && (
        <ActionSheet
          open={deleting === kept.id}
          onOpenChange={() => {
            setDeleting(undefined);
          }}
          title={t('links.page.confirmDelete')}
          message={t('links.page.confirmDeleteMessage')}
          actions={[
            {
              label: t('ui.delete'),
              destructive: true,
              onSelect: () => void links.removePage(link.id, kept.id),
            },
          ]}
        />
      )}
    </>
  );
}
