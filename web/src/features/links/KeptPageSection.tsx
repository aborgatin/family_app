import { useTranslation } from 'react-i18next';
import { useLocation } from 'react-router';
import { CutText, GroupedSection, ListRow } from '@/shared/ui';
import { linkReadingPath } from './linksPaths';
import { PostMedia } from './PostMedia';
import {
  gettingAgainMessage,
  keepingState,
  keptPageHeading,
  keptPageMessages,
  type AskingForPage,
  type KeptPage,
} from './useKeptPage';
import type { Link } from './useLinks';

/** A longer post, and any thread, is read whole on its own screen. */
const LINES = 8;

/**
 * The Link's Kept page on its screen: the pictures of its first post (those of later ones show only
 * where it is read); who wrote it and that post's text, whole when it is short and alone, else its
 * start and «Читать полностью» (`LinkReadingPage`); under it that it isn't complete, and how getting
 * it again goes («Скачать заново» in `LinkMenu`). While there is none, that the server is keeping it,
 * or that it failed («Попробовать ещё раз»); of anything else, nothing.
 */
export function KeptPageSection({
  link,
  page,
  asking,
}: {
  link: Link;
  /** As `useKeptPage` gives it. */
  page: KeptPage | null | undefined;
  asking: AskingForPage;
}) {
  const { t } = useTranslation();
  // The reading screen gives it back, so that this one still goes back to where it was opened from.
  const from: unknown = useLocation().state;
  if (page === undefined) return null;
  if (page === null) return <Keeping link={link} asking={asking} />;

  const heading = keptPageHeading(page, t);
  const [first] = page.posts;
  const { failure } = asking;
  return (
    <>
      <PostMedia link={link} post={first} />
      <GroupedSection
        label={heading}
        messages={[
          ...keptPageMessages(link, t),
          gettingAgainMessage(link, t),
          failure !== undefined && { text: t(failure.key, failure.values), tone: 'error' },
        ]}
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

function Keeping({ link, asking }: { link: Link; asking: AskingForPage }) {
  const { t } = useTranslation();
  const { failure, ask } = asking;
  const state = keepingState(link);
  if (state === undefined && failure === undefined) return null;

  return (
    <GroupedSection
      messages={[failure !== undefined && { text: t(failure.key, failure.values), tone: 'error' }]}
    >
      {state !== undefined && <ListRow title={t(state.title)} />}
      {state?.retry === true && (
        <ListRow accent title={t('links.page.retry')} onClick={() => void ask()} />
      )}
    </GroupedSection>
  );
}
