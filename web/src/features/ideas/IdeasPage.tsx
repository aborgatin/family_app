import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useSession } from '@/features/auth';
import { useFamilyMembers } from '@/features/members';
import { Button, EmptyState, GroupedSection, Initials, ListRow, Page, Sections } from '@/shared/ui';
import { ideaByline } from './ideaTexts';
import { ideaPath } from './ideasPaths';
import { NewIdeaSheet } from './NewIdeaSheet';
import { newIdeaId, useIdeas } from './useIdeas';

interface IdeasPageProps {
  /** Path of Home, where the screen goes back to. */
  homePath: string;
}

/**
 * The Ideas «Идеи» (`/ideas`), back to Home: every Idea, newest activity first, each its title and
 * «<Имя> · вчера», opening its screen; the footer about who sees them; «Предложить идею» under
 * them and as «+» in the nav bar, opening «Новая идея». With none yet, an invitation to suggest
 * the first.
 */
export function IdeasPage({ homePath }: IdeasPageProps) {
  const { t } = useTranslation();
  const ideas = useIdeas();
  const members = useFamilyMembers();
  const memberId = useSession().session.member?.id;
  // The open sheet's new Idea id, made once per opening.
  const [creating, setCreating] = useState<string>();
  const suggest = () => {
    setCreating(newIdeaId());
  };
  const { load } = ideas;
  const now = new Date();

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
          <GroupedSection label={t('ideas.title')} messages={[{ text: t('ideas.footer') }]}>
            {load.value.map((idea) => {
              const author = members?.get(idea.authorId);
              return (
                <ListRow
                  key={idea.id}
                  title={idea.title}
                  wrapTitle
                  subtitle={ideaByline(t, idea, members, now)}
                  leading={author && <Initials name={author.displayName} />}
                  to={ideaPath(idea.id)}
                />
              );
            })}
          </GroupedSection>
          <Button variant="primary" onClick={suggest}>
            {t('ideas.suggest')}
          </Button>
        </Sections>
      )}
      {creating !== undefined && memberId !== undefined && (
        <NewIdeaSheet
          key={creating}
          id={creating}
          add={(id, title, details) => ideas.add(id, memberId, title, details)}
          onClose={() => {
            setCreating(undefined);
          }}
        />
      )}
    </Page>
  );
}
