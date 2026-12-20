import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { GroupedSection, InputRow, Sections, Sheet, TextAreaRow } from '@/shared/ui';

interface NewIdeaSheetProps {
  /** The new Idea's id, made once when the sheet opened, so a retried send repeats it. */
  id: string;
  /** Suggests it; resolves at once, offline too (the Outbox sends it later). */
  add: (id: string, title: string, details: string) => Promise<unknown>;
  /** Closes the sheet: after «Отмена», Esc, or once sent. */
  onClose: () => void;
}

/**
 * «Новая идея»: «Коротко» (required: «Отправить» waits for it) and «Подробнее» (optional), sent
 * only with «Отправить»; «Отмена» drops what was typed.
 */
export function NewIdeaSheet({ id, add, onClose }: NewIdeaSheetProps) {
  const { t } = useTranslation();
  const [title, setTitle] = useState('');
  const [details, setDetails] = useState('');
  const [sending, setSending] = useState(false);

  async function send() {
    setSending(true);
    await add(id, title, details);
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
        <GroupedSection header={t('ideas.details')} messages={[{ text: t('ideas.newFooter') }]}>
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
