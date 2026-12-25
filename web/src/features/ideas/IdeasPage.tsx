import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useFamilyMembers } from '@/features/members';
import {
  Badge,
  Button,
  EmptyState,
  GroupedSection,
  Initials,
  ListRow,
  Page,
  Sections,
  SegmentedControl,
  TabContent,
} from '@/shared/ui';
import { ideaRowByline } from './ideaTexts';
import { ideaPath } from './ideasPaths';
import { useNewIdeaSheet } from './NewIdeaSheet';
import { discussionsByIdea, isAwaitingAnswer, useIdeaComments } from './useIdeaComments';
import { hasStatusBadge, segmentOf, useIdeas, type Idea, type IdeaSegment } from './useIdeas';

const EMPTY_SEGMENT = {
  new: 'ideas.emptyNew',
  active: 'ideas.emptyActive',
  closed: 'ideas.emptyClosed',
} as const;

interface IdeasPageProps {
  /** Path of Home, where the screen goes back to. */
  homePath: string;
}

/**
 * The Ideas «Идеи» (`/ideas`), back to Home: the Ideas of one segment, «Новые · N», «В работе · N»
 * (discussed or being built) or «Закрытые» (done or declined), «Новые» on every visit; newest
 * activity first, each its title, «<Имя> · вчера · 2 комментария», a Badge «Ждёт ответа» while a
 * Question to the author awaits an answer and a Badge «Обсуждаем» or «Не будем», opening
 * its screen; the footer about who sees them; «Предложить идею» under them and as «+» in the nav
 * bar, opening «Новая идея». With none yet, an invitation to suggest the first. The footer shows on
 * an empty segment and with none yet too.
 */
export function IdeasPage({ homePath }: IdeasPageProps) {
  const { t } = useTranslation();
  const { load } = useIdeas();
  const comments = useIdeaComments().load;
  const members = useFamilyMembers();
  const newIdea = useNewIdeaSheet();
  const suggest = newIdea.open;
  const [segment, setSegment] = useState<IdeaSegment>('new');
  const now = new Date();
  const bySegment = inSegments(load.status === 'ready' ? load.value : []);
  const shown = bySegment[segment];
  const discussions = discussionsByIdea(comments.status === 'ready' ? comments.value : []);
  // Who sees the Ideas and who is told: under the list, an empty segment and none at all.
  const footer = <GroupedSection messages={[{ text: t('ideas.footer') }]} />;

  return (
    <Page
      title={t('ideas.title')}
      back={{ to: homePath, title: t('app.name') }}
      actions={<Button icon="add" label={t('ideas.suggest')} onClick={suggest} />}
    >
      {load.status === 'loading' ? (
        <EmptyState role="status">{t('common.loading')}</EmptyState>
      ) : load.value.length === 0 ? (
        <Sections>
          <EmptyState
            action={
              <Button variant="primary" onClick={suggest}>
                {t('ideas.suggest')}
              </Button>
            }
          >
            {t('ideas.empty')}
          </EmptyState>
          {footer}
        </Sections>
      ) : (
        <Sections>
          <GroupedSection>
            <SegmentedControl
              label={t('ideas.segments')}
              labelHidden
              tabs
              name="segment"
              options={[
                { value: 'new', label: t('ideas.segmentNew', { n: bySegment.new.length }) },
                {
                  value: 'active',
                  label: t('ideas.segmentActive', { n: bySegment.active.length }),
                },
                { value: 'closed', label: t('ideas.segmentClosed') },
              ]}
              value={segment}
              onChange={setSegment}
            />
          </GroupedSection>
          <TabContent>
            {shown.length === 0 ? (
              <>
                <EmptyState>{t(EMPTY_SEGMENT[segment])}</EmptyState>
                {footer}
              </>
            ) : (
              <GroupedSection label={t('ideas.title')} messages={[{ text: t('ideas.footer') }]}>
                {shown.map((idea) => {
                  const author = members?.get(idea.authorId);
                  const discussion = discussions.get(idea.id) ?? [];
                  const awaiting = isAwaitingAnswer(idea, discussion);
                  return (
                    <ListRow
                      key={idea.id}
                      title={idea.title}
                      wrapTitle
                      subtitle={ideaRowByline(t, idea, members, discussion.length, now)}
                      badges={
                        awaiting || hasStatusBadge(idea) ? (
                          <>
                            {awaiting && (
                              <Badge tone="attention">{t('ideas.awaitingAnswer')}</Badge>
                            )}
                            {hasStatusBadge(idea) && (
                              <Badge>{t(`ideas.status.${idea.status}`)}</Badge>
                            )}
                          </>
                        ) : undefined
                      }
                      leading={author && <Initials name={author.displayName} />}
                      to={ideaPath(idea.id)}
                    />
                  );
                })}
              </GroupedSection>
            )}
          </TabContent>
          <Button variant="primary" onClick={suggest}>
            {t('ideas.suggest')}
          </Button>
        </Sections>
      )}
      {newIdea.sheet}
    </Page>
  );
}

/** The Ideas of each segment, in the order given. */
function inSegments(ideas: readonly Idea[]): Record<IdeaSegment, Idea[]> {
  const segments: Record<IdeaSegment, Idea[]> = { new: [], active: [], closed: [] };
  for (const idea of ideas) segments[segmentOf(idea)].push(idea);
  return segments;
}
