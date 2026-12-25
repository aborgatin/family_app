import { useTranslation } from 'react-i18next';
import { useLocation } from 'react-router';
import { CutText, GroupedSection, ListRow } from '@/shared/ui';
import { linkReadingPath } from './linksPaths';
import { PostMedia } from './PostMedia';
import { failureMessage } from './useAsking';
import {
  canAskAgain,
  gettingAgainMessage,
  keepingState,
  keptPageHeading,
  keptPageMessages,
  type ArticlePart,
  type AskingForPage,
  type KeptPage,
} from './useKeptPage';
import type { Link } from './useLinks';

/** A longer post, and any thread or article, is read whole on its own screen. */
const LINES = 8;

/** Fills `LINES` on the widest screen. */
const START_CHARACTERS = 1000;

/** The start of an article without its title, which the screen has: its text up to enough of it. */
function startOf(article: readonly ArticlePart[]): string {
  let start = '';
  for (const { kind, text } of article) {
    if (start.length >= START_CHARACTERS) break;
    if (kind === 'PARAGRAPH' || (kind === 'HEADING' && start !== '')) {
      start += (start === '' ? '' : '\n\n') + text;
    }
  }
  return start;
}

/**
 * The Link's Kept page on its screen: the pictures of its first post (those of later ones show only
 * where it is read), without the Link's video, which is on top; who wrote it and that post's text,
 * whole when it is short and alone, else its start and «Читать полностью» (`LinkReadingPage`); under
 * it that it isn't complete, and how getting it again goes («Скачать заново» in `LinkMenu`). Of an
 * article (#319) always the start, without its pictures. While there is none, that the server is
 * keeping it, that it failed («Попробовать ещё раз»), or that the page has no article; of anything
 * else, nothing.
 */
export function KeptPageSection({
  link,
  page,
  asking,
  articles,
}: {
  link: Link;
  /** As `useKeptPage` gives it. */
  page: KeptPage | null | undefined;
  asking: AskingForPage;
  /** Whether the server keeps articles (`useKeepsArticles`). */
  articles: boolean;
}) {
  const { t } = useTranslation();
  // The reading screen gives it back, so that this one still goes back to where it was opened from.
  const from: unknown = useLocation().state;
  if (page === undefined) return null;
  if (page === null) return <Keeping link={link} asking={asking} articles={articles} />;

  const heading = keptPageHeading(page, t);
  const [first] = page.posts;
  return (
    <>
      <PostMedia link={link} post={first} videoElsewhere />
      <GroupedSection
        label={heading}
        messages={[
          ...keptPageMessages(link, t),
          gettingAgainMessage(link, t),
          failureMessage(asking.failure, t),
        ]}
      >
        <CutText
          heading={heading}
          text={first?.text ?? startOf(page.article)}
          lines={LINES}
          more={{
            label: t('links.page.readAll'),
            to: linkReadingPath(link.id),
            state: from,
            always: page.posts.length !== 1,
          }}
        />
      </GroupedSection>
    </>
  );
}

function Keeping({
  link,
  asking,
  articles,
}: {
  link: Link;
  asking: AskingForPage;
  articles: boolean;
}) {
  const { t } = useTranslation();
  const { failure, ask, noArticle } = asking;
  const state = keepingState(link);
  if (state === undefined && failure === undefined && !noArticle) return null;

  return (
    <GroupedSection messages={[failureMessage(failure, t)]}>
      {state !== undefined && <ListRow title={t(state.title)} />}
      {noArticle && <ListRow title={t('links.article.nothing')} />}
      {state?.retry === true && canAskAgain(link, articles) && (
        <ListRow accent title={t('links.page.retry')} onClick={() => void ask()} />
      )}
    </GroupedSection>
  );
}
