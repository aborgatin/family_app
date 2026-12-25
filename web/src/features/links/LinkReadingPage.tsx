import { useTranslation } from 'react-i18next';
import { useLocation, useParams } from 'react-router';
import { GroupedSection, LinkStateScope, Page, Sections, TextRow } from '@/shared/ui';
import { LinksMissing } from './LinksMissing';
import { linkPath } from './linksPaths';
import { keptPageHeading, useKeptPage } from './useKeptPage';
import { PostMedia } from './PostMedia';
import { useLinks, type Link } from './useLinks';

/**
 * A Link's Kept page to read (`/links/:linkId/read`), titled with who wrote it and how many posts
 * there are: every post whole, in order, a line between, its pictures under its text, and whether
 * the page is complete; back to the Link. The texts are in the local store, so they need no
 * connection; a picture does, until it was seen here once. One that goes while open, or its Link, says
 * so.
 */
export function LinkReadingPage() {
  const { t } = useTranslation();
  const { linkId } = useParams();
  const { load } = useLinks();
  const link = load.status === 'ready' ? load.value.find(({ id }) => id === linkId) : undefined;
  if (link === undefined) {
    return <LinksMissing loading={load.status === 'loading'} text={t('links.notFound')} />;
  }
  return <Reading link={link} />;
}

function Reading({ link }: { link: Link }) {
  const { t } = useTranslation();
  const page = useKeptPage(link.id);
  const from: unknown = useLocation().state;
  const path = linkPath(link.id);
  const back = { to: path, title: t('links.link') };
  return (
    // The Link gets back where it was opened from.
    <LinkStateScope state={from} covers={(to) => to === path}>
      {page === undefined || page === null ? (
        <LinksMissing loading={page === undefined} text={t('links.page.notFound')} back={back} />
      ) : (
        <Page title={keptPageHeading(page, t)} back={back}>
          <Sections>
            <GroupedSection
              messages={[link.keptIncomplete === true && { text: t('links.page.incomplete') }]}
            >
              {/* A post never moves in its Kept page, so its place is its key. */}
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
            </GroupedSection>
          </Sections>
        </Page>
      )}
    </LinkStateScope>
  );
}
