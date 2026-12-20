import { useCallback } from 'react';
import { useTranslation } from 'react-i18next';
import { useNavigate, useParams } from 'react-router';
import { useSession } from '@/features/auth';
import { useFamilyMembers } from '@/features/members';
import {
  autoSaveMessages,
  ConfirmRow,
  EmptyState,
  GroupedSection,
  InputRow,
  Page,
  Sections,
  StatusSteps,
  TextAreaRow,
  useAutoSaveText,
} from '@/shared/ui';
import { ideaByline } from './ideaTexts';
import { IDEAS_PATH } from './ideasPaths';
import { canChange, useIdeas, type Idea, type IdeaStatus, type IdeaStep } from './useIdeas';

type Ideas = ReturnType<typeof useIdeas>;

/**
 * An Idea's screen (`/ideas/:ideaId`), back to the Ideas: its title as the large title, «<Имя> ·
 * вчера» under it, and its details in a card. Its author, while it is «Новая», fixes «Коротко» and
 * «Подробнее» in place (auto-saved) and deletes it after «Удалить идею „…“ вместе с
 * обсуждением?»; anyone else, or once it has moved on, reads it only. Under it «Статус», where any
 * Member moves it by a step, after «Перевести в «…»?». An unknown Idea, or one deleted while the
 * screen is open, says so.
 */
export function IdeaPage() {
  const { t } = useTranslation();
  const { ideaId } = useParams();
  const ideas = useIdeas();
  const members = useFamilyMembers();
  const memberId = useSession().session.member?.id;
  const navigate = useNavigate();
  const back = { to: IDEAS_PATH, title: t('ideas.title') };

  const { load } = ideas;
  const idea = load.status === 'ready' ? load.value.find(({ id }) => id === ideaId) : undefined;
  if (idea === undefined) {
    return (
      <Page title={t('ideas.pageTitle')} back={back}>
        <EmptyState role="status">
          {load.status === 'ready' ? t('ideas.notFound') : t('common.loading')}
        </EmptyState>
      </Page>
    );
  }

  const changeable = canChange(idea, memberId);
  return (
    <Page title={idea.title} subtitle={ideaByline(t, idea, members, new Date())} back={back}>
      <Sections>
        {changeable ? (
          <IdeaFields key={idea.id} idea={idea} ideas={ideas} />
        ) : (
          idea.details !== null && (
            <GroupedSection label={t('ideas.details')}>
              <TextAreaRow
                readOnly
                label={t('ideas.details')}
                name="details"
                value={idea.details}
                onChange={() => undefined}
              />
            </GroupedSection>
          )
        )}
        <IdeaStatusSteps idea={idea} ideas={ideas} />
        {changeable && (
          <GroupedSection>
            <ConfirmRow
              title={t('ideas.delete')}
              confirm={{
                title: t('ideas.confirmDelete', { title: idea.title }),
                action: t('ui.delete'),
              }}
              onConfirm={() => {
                // Leave first: the Idea is gone from the local store as soon as it is deleted.
                void navigate(back.to, { replace: true });
                void ideas.remove(idea);
              }}
            />
          </GroupedSection>
        )}
      </Sections>
    </Page>
  );
}

/** «Коротко» (required) and «Подробнее», each saved on its own. */
function IdeaFields({ idea, ideas }: { idea: Idea; ideas: Ideas }) {
  const { t } = useTranslation();
  const { retitle, describe } = ideas;
  const title = useAutoSaveText({
    name: 'title',
    saved: idea.title,
    save: useCallback((value: string) => retitle(idea, value), [idea, retitle]),
    required: true,
  });
  const details = useAutoSaveText({
    name: 'details',
    saved: idea.details ?? '',
    save: useCallback((value: string) => describe(idea, value), [idea, describe]),
  });
  return (
    <GroupedSection messages={autoSaveMessages([title.failure, details.failure])}>
      <InputRow label={t('ideas.short')} autoComplete="off" {...title.input} />
      <TextAreaRow label={t('ideas.details')} {...details.input} />
    </GroupedSection>
  );
}

/** «Готово» last, or «Не будем» in its place for a declined Idea. */
function stepsOf(idea: Idea): readonly IdeaStatus[] {
  return ['new', 'discussing', 'in_progress', idea.status === 'declined' ? 'declined' : 'done'];
}

/** «Статус»: the steps, a tap on another one asking first. */
function IdeaStatusSteps({ idea, ideas }: { idea: Idea; ideas: Ideas }) {
  const { t } = useTranslation();
  const { move } = ideas;
  return (
    <GroupedSection header={t('ideas.status.label')} messages={[{ text: t('ideas.statusFooter') }]}>
      <StatusSteps
        label={t('ideas.status.label')}
        steps={stepsOf(idea).map((status) => ({
          value: status,
          label: t(`ideas.status.${status}`),
        }))}
        value={idea.status}
        confirm={(step) => ({
          title: t('ideas.confirmStatus', { status: step.label }),
          action: t('ideas.moveStatus'),
        })}
        onChange={(status) => {
          // «Не будем» is only ever the current step: it never asks to move there.
          if (status !== 'declined') void move(idea, status satisfies IdeaStep);
        }}
      />
    </GroupedSection>
  );
}
