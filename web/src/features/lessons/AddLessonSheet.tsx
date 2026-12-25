import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { fieldMessageKey, type FieldMessages } from '@/shared/api';
import { dayOf } from '@/shared/dates';
import { DateRow, GroupedSection, Sheet, useFooterLines } from '@/shared/ui';
import type { Course } from './courseRows';
import { lessonDayError } from './lessonLimits';

interface AddLessonSheetProps {
  course: Course;
  /** Saves it in the local store and the Outbox; resolves at once, offline too. */
  add: (day: string) => Promise<unknown>;
  /** Closes the sheet: after «Отмена», Esc, or once added. */
  onClose: () => void;
}

/** «Добавить урок»: a Lesson outside the schedule, by its day alone, today at first. */
export function AddLessonSheet({ course, add, onClose }: AddLessonSheetProps) {
  const { t } = useTranslation();
  const lines = useFooterLines();
  const [day, setDay] = useState(() => dayOf(new Date()));
  const [fieldErrors, setFieldErrors] = useState<FieldMessages<'day'>>({});

  async function done() {
    const errors: FieldMessages<'day'> = {};
    errors.day =
      day === '' ? fieldMessageKey('required') : lessonDayError(day, course, dayOf(new Date()));
    setFieldErrors(errors);
    if (errors.day !== undefined) return;

    await add(day);
    onClose();
  }

  return (
    <Sheet
      open
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
      title={t('lessons.addLesson')}
      onDone={() => void done()}
    >
      <GroupedSection messages={lines.form({ fields: ['day'], fieldErrors })}>
        <DateRow label={t('lessons.lessonDay')} name="day" value={day} onChange={setDay} />
      </GroupedSection>
    </Sheet>
  );
}
