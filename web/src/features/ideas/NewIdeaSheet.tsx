import { useCallback, useState, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { useLocation } from 'react-router';
import { useConnectedAssistant } from '@/features/assistants';
import { useSession } from '@/features/auth';
import { ASSISTANTS_SETTINGS_PATH } from '@/features/assistants';
import { GroupedSection, InputRow, Sections, Sheet, TextAreaRow } from '@/shared/ui';
import { newIdeaId, useIdeas } from './useIdeas';

/**
 * «Новая идея» opened from a screen (the Ideas, Settings «Идеи»): `open` opens it with a new
 * Idea's id, made once per opening, so a retried send repeats it; `sheet` is the open sheet, to
 * render, or nothing. It suggests the Idea as the signed-in Member, then calls `onSent`. Going
 * anywhere, the same screen too (its «Подключить ассистента» from Settings), closes it.
 */
export function useNewIdeaSheet(onSent?: () => void): { open: () => void; sheet: ReactNode } {
  const memberId = useSession().session.member?.id;
  const { key: here } = useLocation();
  const [opened, setOpened] = useState<{ id: string; at: string }>();
  const open = useCallback(() => {
    setOpened({ id: newIdeaId(), at: here });
  }, [here]);
  const sheet = opened?.at === here && memberId !== undefined && (
    <NewIdeaSheet
      key={opened.id}
      id={opened.id}
      authorId={memberId}
      onSent={onSent}
      onClose={() => {
        setOpened(undefined);
      }}
    />
  );
  return { open, sheet };
}

interface NewIdeaSheetProps {
  /** The new Idea's id, made once when the sheet opened, so a retried send repeats it. */
  id: string;
  /** The signed-in Member, its author. */
  authorId: string;
  /** After it is suggested: at once, offline too (the Outbox sends it later). */
  onSent?: () => void;
  /** Closes the sheet: after «Отмена», Esc, or once sent. */
  onClose: () => void;
}

/**
 * «Новая идея»: «Коротко» (required: «Отправить» waits for it) and «Подробнее» (optional), sent
 * only with «Отправить»; «Отмена» drops what was typed. Its footer tells a Member with an
 * Assistant connection they can add an Idea by voice, and offers one without any to connect one
 * in Settings «Ассистенты» (#197), the link alone on its line; offline, neither.
 */
function NewIdeaSheet({ id, authorId, onSent, onClose }: NewIdeaSheetProps) {
  const { t } = useTranslation();
  const { add } = useIdeas();
  const [title, setTitle] = useState('');
  const [details, setDetails] = useState('');
  const [sending, setSending] = useState(false);
  const assistant = useConnectedAssistant();

  async function send() {
    setSending(true);
    await add(id, authorId, title, details);
    onSent?.();
    onClose();
  }

  return (
    <Sheet
      open
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
      title={t('ideas.newTitle')}
      doneLabel={t('ideas.send')}
      doneDisabled={title.trim() === ''}
      onDone={() => void send()}
      busy={sending}
    >
      <Sections>
        <GroupedSection header={t('ideas.short')}>
          <InputRow
            labelHidden
            label={t('ideas.short')}
            name="title"
            autoComplete="off"
            value={title}
            onChange={setTitle}
          />
        </GroupedSection>
        <GroupedSection
          header={t('ideas.details')}
          messages={[
            { text: t('ideas.newFooter') },
            assistant != null && { text: t('ideas.byVoice', { assistant }) },
            assistant === null && {
              link: { label: t('ideas.connectAssistant'), to: ASSISTANTS_SETTINGS_PATH },
            },
          ]}
        >
          <TextAreaRow
            label={t('ideas.details')}
            name="details"
            value={details}
            onChange={setDetails}
          />
        </GroupedSection>
      </Sections>
    </Sheet>
  );
}
