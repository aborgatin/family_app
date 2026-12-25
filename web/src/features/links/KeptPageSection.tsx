import { useCallback } from 'react';
import { useTranslation } from 'react-i18next';
import { useLocation } from 'react-router';
import { CutText, GroupedSection, ListRow } from '@/shared/ui';
import { linkReadingPath } from './linksPaths';
import { PostMedia } from './PostMedia';
import { useAsking } from './useAsking';
import { keepingState, keptPageHeading, useKeptPage } from './useKeptPage';
import type { Link, Links } from './useLinks';

/** A longer post, and any thread, is read whole on its own screen. */
const LINES = 8;

/**
 * The Link's Kept page on its screen: the pictures of its first post (those of later ones show only
 * where it is read), without the Link's video, which is on top; who wrote it and that post's text, whole when it is short and alone, else its
 * start and «Читать полностью» (`LinkReadingPage`); under it that it isn't complete. While there is
 * none, that the server is keeping it, or that it failed («Попробовать ещё раз»); of anything else,
 * nothing.
 */
export function KeptPageSection({
  link,
  askForPage,
}: {
  link: Link;
  askForPage: Links['askForPage'];
}) {
  const { t } = useTranslation();
  const page = useKeptPage(link.id);
  // The reading screen gives it back, so that this one still goes back to where it was opened from.
  const from: unknown = useLocation().state;
  if (page === undefined) return null;
  if (page === null) return <Keeping link={link} askForPage={askForPage} />;

  const heading = keptPageHeading(page, t);
  const [first] = page.posts;
  return (
    <>
      <PostMedia link={link} post={first} videoElsewhere />
      <GroupedSection
        label={heading}
        messages={[link.keptIncomplete === true && { text: t('links.page.incomplete') }]}
      >
        <CutText
          heading={heading}
          text={first?.text ?? ''}
          lines={LINES}
          more={{
            label: t('links.page.readAll'),
            to: linkReadingPath(link.id),
            state: from,
            always: page.posts.length > 1,
          }}
        />
      </GroupedSection>
    </>
  );
}

function Keeping({ link, askForPage }: { link: Link; askForPage: Links['askForPage'] }) {
  const { t } = useTranslation();
  const { id } = link;
  const { failure, ask } = useAsking(
    useCallback(() => askForPage(id), [id, askForPage]),
    'links.page.needsInternet',
  );
  const state = keepingState(link);
  if (state === undefined) return null;

  return (
    <GroupedSection
      messages={[failure !== undefined && { text: t(failure.key, failure.values), tone: 'error' }]}
    >
      <ListRow title={t(state.title)} />
      {state.retry && <ListRow accent title={t('links.page.retry')} onClick={() => void ask()} />}
    </GroupedSection>
  );
}
