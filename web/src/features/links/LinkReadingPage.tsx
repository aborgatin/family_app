import { useTranslation } from 'react-i18next';
import { useLocation, useParams } from 'react-router';
import { ArticleRow, GroupedSection, LinkStateScope, Page, Sections, TextRow } from '@/shared/ui';
import { LinksMissing } from './LinksMissing';
import { linkPath } from './linksPaths';
import { PostMedia } from './PostMedia';
import {
  isArticle,
  keptPageHeading,
  keptPageMessages,
  useKeptPage,
  type KeptPage,
} from './useKeptPage';
import { useLinks, type Link } from './useLinks';
import { useLeaveGonePicture } from './useOpenPicture';

/**
 * A Link's Kept page to read (`/links/:linkId/read`), titled with who wrote it and how many posts
 * there are: every post whole, in order, a line between, its pictures and the Link's Kept video
 * under its text, and whether the page is complete; an article (#319) as one text; back to the Link.
 * The texts are in the local store, so they need no connection; the video does, and a picture until
 * it was seen here once. One that goes while open, or its Link, says so.
 */
export function LinkReadingPage() {
  const { t } = useTranslation();
  const { linkId } = useParams();
  const links = useLinks();
  const page = useKeptPage(linkId ?? '');
  useLeaveGonePicture(links, linkId, page);
  const { load } = links;
  const link = load.status === 'ready' ? load.value.find(({ id }) => id === linkId) : undefined;
  if (link === undefined) {
    return <LinksMissing loading={load.status === 'loading'} text={t('links.notFound')} />;
  }
  return <Reading link={link} page={page} />;
}

/** `page`: as `useKeptPage` gives it. */
function Reading({ link, page }: { link: Link; page: KeptPage | null | undefined }) {
  const { t } = useTranslation();
  const from: unknown = useLocation().state;
  const path = linkPath(link.id);
  const back = { to: path, title: t('links.link') };
  return (
    // The Link gets back where it was opened from.
    <LinkStateScope state={from} covers={(to) => to === path}>
      {page === undefined || page === null ? (
        <LinksMissing
          loading={page === undefined}
          text={t(isArticle(link) ? 'links.article.notFound' : 'links.page.notFound')}
          back={back}
        />
      ) : (
        <Page title={keptPageHeading(page, t)} back={back}>
          <Sections>
            <GroupedSection messages={keptPageMessages(link, t)}>
              {/* Posts have no ids. One moves only when the thread's start is got later. */}
              {page.posts.map(
                (post, place) =>
                  (post.text !== '' || post.media.length > 0) && (
                    <TextRow
                      key={place}
                      text={post.text}
                      below={<PostMedia link={link} post={post} />}
                    />
                  ),
              )}
              {page.article.length > 0 && (
                <ArticleRow
                  parts={page.article.map(({ kind, text, media }) => ({
                    heading: kind === 'HEADING',
                    text,
                    ...(media.length > 0 && {
                      picture: <PostMedia link={link} post={{ text, media }} />,
                    }),
                  }))}
                />
              )}
            </GroupedSection>
          </Sections>
        </Page>
      )}
    </LinkStateScope>
  );
}
