import { useCallback, useEffect, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useNavigate, useParams } from 'react-router';
import { useSession } from '@/features/auth';
import { useFamilyMembers } from '@/features/members';
import {
  autoSaveMessages,
  CommentRow,
  Composer,
  ConfirmRow,
  EmptyState,
  GroupedSection,
  InputRow,
  ListRow,
  NavMenu,
  Page,
  Sections,
  type SectionMessage,
  Sheet,
  StatusSteps,
  TextAreaRow,
  useAutoSaveText,
} from '@/shared/ui';
import { commentByline, ideaByline, issueLabel } from './ideaTexts';
import { IDEAS_PATH, ideaPath } from './ideasPaths';
import {
  awaitedQuestion,
  canAskAuthor,
  discussionsByIdea,
  useIdeaComments,
  type IdeaComment,
} from './useIdeaComments';
import { canChange, stepsOf, useIdeas, type Idea, type IdeaStep } from './useIdeas';

type Ideas = ReturnType<typeof useIdeas>;

/** How long «Статус»'s footer says «Ссылка скопирована». */
const COPIED_MS = 3000;

type Copy = 'idle' | 'copied' | 'failed';

/**
 * «Скопировать ссылку»: copies the Idea's app link (this origin's `/ideas/:id`, what
 * `/grill-with-docs idea <link>` takes) and returns the footer line saying how it went, «Ссылка
 * скопирована» for `COPIED_MS`.
 */
function useCopyLink(ideaId: string | undefined) {
  const { t } = useTranslation();
  const [copy, setCopy] = useState<Copy>('idle');
  useEffect(() => {
    if (copy !== 'copied') return;
    const timer = setTimeout(() => {
      setCopy('idle');
    }, COPIED_MS);
    return () => {
      clearTimeout(timer);
    };
  }, [copy]);

  async function copyLink() {
    if (ideaId === undefined) return;
    setCopy('idle');
    try {
      await navigator.clipboard.writeText(new URL(ideaPath(ideaId), window.location.origin).href);
      setCopy('copied');
    } catch {
      setCopy('failed');
    }
  }

  const message: SectionMessage | undefined =
    copy === 'copied'
      ? { text: t('ideas.linkCopied'), announce: true }
      : copy === 'failed'
        ? { text: t('ideas.copyLinkFailed'), tone: 'error' }
        : undefined;
  return { copyLink, message };
}
type Comments = ReturnType<typeof useIdeaComments>;

/**
 * An Idea's screen (`/ideas/:ideaId`), back to the Ideas: its title as the large title, «<Имя> ·
 * вчера» under it, and its details in a card. Its author, while it is «Новая», fixes «Коротко» and
 * «Подробнее» in place (auto-saved) and deletes it after «Удалить идею „…“ вместе с
 * обсуждением?»; anyone else, or once it has moved on, reads it only. Under it «Статус», where any
 * Member moves it by a step, after «Перевести в «…»?», or declines it from «Готово» with a reason
 * («Почему не будем?»). Then «Обсуждение»: its comments, oldest first, and the Composer. An
 * unknown Idea, or one deleted while the screen is open, says so.
 */
export function IdeaPage() {
  const { t } = useTranslation();
  const { ideaId } = useParams();
  const ideas = useIdeas();
  const comments = useIdeaComments();
  const members = useFamilyMembers();
  const memberId = useSession().session.member?.id;
  const navigate = useNavigate();
  const back = { to: IDEAS_PATH, title: t('ideas.title') };
  const { copyLink, message: copied } = useCopyLink(ideaId);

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
    <Page
      title={idea.title}
      subtitle={ideaByline(t, idea, members, new Date())}
      back={back}
      actions={
        <NavMenu
          label={t('ideas.more')}
          items={[{ label: t('ideas.copyLink'), onSelect: () => void copyLink() }]}
        />
      }
    >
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
        <IdeaStatusSteps
          idea={idea}
          ideas={ideas}
          comments={comments}
          memberId={memberId}
          copied={copied}
        />
        <Discussion idea={idea} comments={comments} memberId={memberId} />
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

interface IdeaStatusStepsProps {
  idea: Idea;
  ideas: Ideas;
  comments: Comments;
  memberId: string | undefined;
  /** How «Скопировать ссылку» went, shown above the footer. */
  copied: SectionMessage | undefined;
}

/**
 * «Статус»: the steps, a tap on another one asking first; «Готово» offers «Не будем» too, which
 * asks why and sends the reason as a comment that declines the Idea. Under them «Issue #123», its
 * issue link, once an Assistant has set one (#197). The footer also says how «Скопировать
 * ссылку» went (#193).
 */
function IdeaStatusSteps({ idea, ideas, comments, memberId, copied }: IdeaStatusStepsProps) {
  const { t } = useTranslation();
  const { move } = ideas;
  const [declining, setDeclining] = useState(false);
  return (
    <GroupedSection
      header={t('ideas.status.label')}
      messages={[copied ?? false, { text: t('ideas.statusFooter') }]}
    >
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
          ...(step.value === 'done' && {
            alternative: { value: 'declined', label: t('ideas.decline') },
          }),
        })}
        onChange={(status) => {
          if (status === 'declined') setDeclining(true);
          else void move(idea, status satisfies IdeaStep);
        }}
      />
      {idea.issueUrl != null && (
        <ListRow href={idea.issueUrl} title={issueLabel(t, idea.issueUrl)} />
      )}
      {declining && memberId !== undefined && (
        <DeclineSheet
          onDecline={(reason) => comments.decline(idea, memberId, reason)}
          onClose={() => {
            setDeclining(false);
          }}
        />
      )}
    </GroupedSection>
  );
}

/** «Почему не будем?»: the reason, required; «Готово» sends it and closes at once. */
function DeclineSheet({
  onDecline,
  onClose,
}: {
  onDecline: (reason: string) => Promise<void>;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const [reason, setReason] = useState('');
  return (
    <Sheet
      open
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
      title={t('ideas.declineTitle')}
      doneDisabled={reason.trim() === ''}
      onDone={() => {
        void onDecline(reason);
        onClose();
      }}
    >
      <GroupedSection>
        <TextAreaRow
          label={t('ideas.declineReason')}
          name="reason"
          value={reason}
          onChange={setReason}
        />
      </GroupedSection>
    </Sheet>
  );
}

interface DiscussionProps {
  idea: Idea;
  comments: Comments;
  memberId: string | undefined;
}

/**
 * «Обсуждение»: the Idea's comments, oldest first, the open question marked «Ждёт ответа», then
 * the Composer; «Вопрос к автору» for Members other than the author.
 */
function Discussion({ idea, comments, memberId }: DiscussionProps) {
  const { t } = useTranslation();
  const members = useFamilyMembers();
  const [text, setText] = useState('');
  const [asking, setAsking] = useState(false);
  const { load, comment } = comments;
  const discussion: readonly IdeaComment[] =
    (load.status === 'ready' ? discussionsByIdea(load.value).get(idea.id) : undefined) ?? [];
  const awaited = awaitedQuestion(idea, discussion);
  const now = new Date();
  return (
    <GroupedSection
      header={t('ideas.discussion')}
      messages={[{ text: t('ideas.discussionFooter') }]}
      below={
        <Composer
          label={t('ideas.comment')}
          sendLabel={t('ideas.sendComment')}
          value={text}
          onChange={setText}
          onSend={() => {
            if (memberId === undefined) return;
            void comment(idea, memberId, text, asking);
            setText('');
            setAsking(false);
          }}
          {...(canAskAuthor(idea, memberId) && {
            toggle: { label: t('ideas.askAuthor'), pressed: asking, onPressedChange: setAsking },
          })}
        />
      }
    >
      {discussion.map((written) => {
        const isAwaited = written.id === awaited?.id;
        return (
          <CommentRow
            key={written.id}
            name={members?.get(written.authorId)?.displayName}
            meta={commentByline(t, written, members, now)}
            text={written.text}
            {...(isAwaited && { badge: t('ideas.awaitingAnswer'), tinted: true })}
          />
        );
      })}
    </GroupedSection>
  );
}
