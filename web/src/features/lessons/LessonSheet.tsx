import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { fieldMessageKey, type FieldMessages } from '@/shared/api';
import { useNow } from '@/shared/clock';
import { dayOf } from '@/shared/dates';
import {
  ConfirmRow,
  DateRow,
  GroupedSection,
  Sections,
  SegmentedControl,
  Sheet,
  SwitchRow,
  useFooterLines,
} from '@/shared/ui';
import { hasScheduledLesson, type Lesson } from './courseLessons';
import { lessonDayError } from './lessonLimits';
import { nextLessonDay, pastDay } from './lessonTexts';
import type { LessonOutcome } from './lessonChange';
import type { ShownCourse } from './useCourses';

interface LessonSheetProps {
  course: ShownCourse;
  /** The Lesson tapped, as it was then. */
  lesson: Lesson;
  /** Saves it in the local store and the Outbox; resolves at once, offline too. */
  save: (outcome: LessonOutcome) => Promise<unknown>;
  /** Deletes an added Lesson, after asking. */
  remove: (id: string) => Promise<unknown>;
  /** Closes the sheet: after «Отмена», Esc, or once saved or deleted. */
  onClose: () => void;
}

/**
 * One Lesson, titled with its day: «Состоится» («Прошёл» once its day is over), «Перенести» with
 * «Новая дата», or «Отменить» with «Списать урок», as it is now. «Состоится» undoes a cancellation
 * and a move, only the cancellation once the scheduled day has no Lesson any more. An added Lesson
 * also has «Удалить урок».
 */
export function LessonSheet({ course, lesson, save, remove, onClose }: LessonSheetProps) {
  const { t } = useTranslation();
  const now = useNow();
  const lines = useFooterLines();
  const [kind, setKind] = useState<LessonOutcome['kind']>(
    lesson.cancelled === true ? 'cancelled' : lesson.movedFrom !== undefined ? 'moved' : 'held',
  );
  // A moved Lesson's new day is the one it is on, also when it was cancelled there.
  const [day, setDay] = useState(lesson.movedFrom === undefined ? '' : lesson.day);
  const [stillCounts, setStillCounts] = useState(lesson.stillCounts === true);
  const [fieldErrors, setFieldErrors] = useState<FieldMessages<'day'>>({});

  const isPast = lesson.day < dayOf(now);
  const { addedId } = lesson;

  async function done() {
    if (kind === 'moved') {
      // Its own day, once it has no Lesson any more, is a day like any other.
      const known =
        day === lesson.day || (day === lesson.movedFrom && hasScheduledLesson(course, day));
      const errors: FieldMessages<'day'> = {};
      if (day === '') errors.day = fieldMessageKey('required');
      else if (!known) errors.day = lessonDayError(day, course, dayOf(new Date()));
      setFieldErrors(errors);
      if (errors.day !== undefined) return;
      await save({ kind, day });
    } else {
      await save(kind === 'cancelled' ? { kind, stillCounts } : { kind });
    }
    onClose();
  }

  return (
    <Sheet
      open
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
      title={isPast ? pastDay(t, lesson.day, now) : nextLessonDay(t, lesson.day)}
      onDone={() => void done()}
    >
      <Sections>
        <GroupedSection
          messages={[
            ...(kind === 'moved' ? lines.form({ fields: ['day'], fieldErrors }) : []),
            kind === 'cancelled' &&
              !stillCounts && { row: 'stillCounts', text: t('lessons.staysPaid') },
          ]}
        >
          <SegmentedControl
            label={t('lessons.outcome.label')}
            labelHidden
            name="outcome"
            options={[
              {
                value: 'held',
                label: isPast ? t('lessons.outcome.heldPast') : t('lessons.outcome.held'),
              },
              { value: 'moved', label: t('lessons.outcome.moved') },
              { value: 'cancelled', label: t('lessons.outcome.cancelled') },
            ]}
            value={kind}
            onChange={setKind}
          />
          {kind === 'moved' && (
            <DateRow label={t('lessons.newDay')} name="day" value={day} onChange={setDay} />
          )}
          {kind === 'cancelled' && (
            <SwitchRow
              label={t('lessons.stillCounts')}
              name="stillCounts"
              value={stillCounts}
              onChange={setStillCounts}
            />
          )}
        </GroupedSection>
        {addedId !== undefined && (
          <GroupedSection>
            <ConfirmRow
              title={t('lessons.deleteLesson')}
              confirm={{ title: t('lessons.confirmDeleteLesson'), action: t('ui.delete') }}
              onConfirm={() => {
                void remove(addedId);
                onClose();
              }}
            />
          </GroupedSection>
        )}
      </Sections>
    </Sheet>
  );
}
