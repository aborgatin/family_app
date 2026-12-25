import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { fieldMessageKey, type FieldMessages } from '@/shared/api';
import { dayOf } from '@/shared/dates';
import { ConfirmRow, DateRow, GroupedSection, Sections, Sheet, useFooterLines } from '@/shared/ui';
import type { BreakDetails, Course, CourseBreak } from './courseRows';
import { isBreakEnd, lessonDayError } from './lessonLimits';

interface BreakSheetProps {
  course: Course;
  /** The Break tapped, as it was then; none: a new one. */
  opened: CourseBreak | undefined;
  /** Saves it in the local store and the Outbox; resolves at once, offline too. */
  save: (days: BreakDetails) => Promise<unknown>;
  /** Deletes the Break opened, after asking. */
  remove: (id: string) => Promise<unknown>;
  /** Closes the sheet: after «Отмена», Esc, or once saved or deleted. */
  onClose: () => void;
}

/**
 * «Перерыв» of a Course: its first day, today at first, and its last one, left blank while it isn't
 * known. A Break there is also has «Удалить перерыв», which gives its Lessons back; to end one,
 * set its last day.
 */
export function BreakSheet({ course, opened, save, remove, onClose }: BreakSheetProps) {
  const { t } = useTranslation();
  const lines = useFooterLines();
  const [firstDay, setFirstDay] = useState(() => opened?.firstDay ?? dayOf(new Date()));
  const [lastDay, setLastDay] = useState(opened?.lastDay ?? '');
  const [fieldErrors, setFieldErrors] = useState<FieldMessages<keyof BreakDetails>>({});

  async function done() {
    const today = dayOf(new Date());
    const errors: FieldMessages<keyof BreakDetails> = {};
    errors.firstDay =
      firstDay === '' ? fieldMessageKey('required') : lessonDayError(firstDay, course, today);
    if (errors.firstDay === undefined && lastDay !== '' && !isBreakEnd(lastDay, firstDay, today)) {
      errors.lastDay = 'lessons.breakLastDayInvalid';
    }
    setFieldErrors(errors);
    if (errors.firstDay !== undefined || errors.lastDay !== undefined) return;

    await save({ firstDay, lastDay: lastDay === '' ? null : lastDay });
    onClose();
  }

  return (
    <Sheet
      open
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
      title={t('lessons.break')}
      onDone={() => void done()}
    >
      <Sections>
        <GroupedSection
          messages={[
            ...lines.form({ fields: ['firstDay', 'lastDay'], fieldErrors }),
            lastDay === '' && { row: 'lastDay', text: t('lessons.breakLastDayHint') },
          ]}
        >
          <DateRow
            label={t('lessons.breakFirstDay')}
            name="firstDay"
            value={firstDay}
            onChange={setFirstDay}
          />
          <DateRow
            label={t('lessons.breakLastDay')}
            name="lastDay"
            value={lastDay}
            onChange={setLastDay}
          />
        </GroupedSection>
        {opened !== undefined && (
          <GroupedSection>
            <ConfirmRow
              title={t('lessons.deleteBreak')}
              confirm={{ title: t('lessons.confirmDeleteBreak'), action: t('ui.delete') }}
              onConfirm={() => {
                void remove(opened.id);
                onClose();
              }}
            />
          </GroupedSection>
        )}
      </Sections>
    </Sheet>
  );
}
