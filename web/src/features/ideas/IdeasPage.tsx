import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useSession } from '@/features/auth';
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
} from '@/shared/ui';
import { ideaByline } from './ideaTexts';
import { ideaPath } from './ideasPaths';
import { NewIdeaSheet } from './NewIdeaSheet';
import { newIdeaId, segmentOf, useIdeas, type Idea, type IdeaSegment } from './useIdeas';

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
 * activity first, each its title, «<Имя> · вчера» and a Badge «Обсуждаем» or «Не будем», opening
 * its screen; the footer about who sees them; «Предложить идею» under them and as «+» in the nav
 * bar, opening «Новая идея». With none yet, an invitation to suggest the first.
 */
export function IdeasPage({ homePath }: IdeasPageProps) {
  const { t } = useTranslation();
  const ideas = useIdeas();
  const members = useFamilyMembers();
  const memberId = useSession().session.member?.id;
  // The open sheet's new Idea id, made once per opening.
  const [newId, setNewId] = useState<string>();
  const [segment, setSegment] = useState<IdeaSegment>('new');
  const suggest = () => {
    setNewId(newIdeaId());
  };
  const { load } = ideas;
  const now = new Date();
  const shown =
    load.status === 'ready' ? load.value.filter((idea) => segmentOf(idea) === segment) : [];

  return (
    <Page
      title={t('ideas.title')}
      back={{ to: homePath, title: t('app.name') }}
      actions={<Button icon="add" label={t('ideas.suggest')} onClick={suggest} />}
    >
      {load.status === 'loading' ? (
        <EmptyState role="status">{t('common.loading')}</EmptyState>
      ) : load.value.length === 0 ? (
        <EmptyState
          action={
            <Button variant="primary" onClick={suggest}>
              {t('ideas.suggest')}
            </Button>
          }
        >
          {t('ideas.empty')}
        </EmptyState>
      ) : (
        <Sections>
          <GroupedSection>
            <SegmentedControl
              label={t('ideas.segments')}
              labelHidden
              name="segment"
              options={[
                { value: 'new', label: t('ideas.segmentNew', { n: count(load.value, 'new') }) },
                {
                  value: 'active',
                  label: t('ideas.segmentActive', { n: count(load.value, 'active') }),
                },
                { value: 'closed', label: t('ideas.segmentClosed') },
              ]}
              value={segment}
              onChange={setSegment}
            />
          </GroupedSection>
          {shown.length === 0 ? (
            <EmptyState>{t(EMPTY_SEGMENT[segment])}</EmptyState>
          ) : (
            <GroupedSection label={t('ideas.title')} messages={[{ text: t('ideas.footer') }]}>
              {shown.map((idea) => {
                const author = members?.get(idea.authorId);
                return (
                  <ListRow
                    key={idea.id}
                    title={idea.title}
                    wrapTitle
                    subtitle={ideaByline(t, idea, members, now)}
                    badges={
                      idea.status === 'discussing' || idea.status === 'declined' ? (
                        <Badge>{t(`ideas.status.${idea.status}`)}</Badge>
                      ) : undefined
                    }
                    leading={author && <Initials name={author.displayName} />}
                    to={ideaPath(idea.id)}
                  />
                );
              })}
            </GroupedSection>
          )}
          <Button variant="primary" onClick={suggest}>
            {t('ideas.suggest')}
          </Button>
        </Sections>
      )}
      {newId !== undefined && memberId !== undefined && (
        <NewIdeaSheet
          key={newId}
          id={newId}
          add={(id, title, details) => ideas.add(id, memberId, title, details)}
          onClose={() => {
            setNewId(undefined);
          }}
        />
      )}
    </Page>
  );
}

function count(ideas: readonly Idea[], segment: IdeaSegment): number {
  return ideas.filter((idea) => segmentOf(idea) === segment).length;
}
