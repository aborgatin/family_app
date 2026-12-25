import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { fieldMessageKey, type FieldMessages } from '@/shared/api';
import { useNow } from '@/shared/clock';
import { dayOf } from '@/shared/dates';
import { ConfirmRow, DateRow, GroupedSection, ListRow, Sections, Sheet } from '@/shared/ui';
import { CourseFields, type CourseField } from './CourseFields';
import { courseInput, detailsOf, inputErrors, type SharedDetails } from './courseInput';
import { earliestScheduleDay, isScheduleDay } from './lessonLimits';
import { lastSchedule, sameWeekdays, scheduleChange } from './scheduleChange';
import type { CourseChanges, ShownCourse } from './useCourses';

interface EditCourseSheetProps {
  /** The Course as it was when the sheet opened fills the form. */
  course: ShownCourse;
  /** Saves the changes in the local store and the Outbox; resolves at once, offline too. */
  save: (changes: CourseChanges) => Promise<unknown>;
  /** Finishes the Course after today. */
  finish: () => Promise<unknown>;
  /** Resumes a finished Course from today. */
  resume: () => Promise<unknown>;
  /** Deletes the Course; the screen goes where its back link does. */
  remove: () => void;
  /** Closes the sheet: after «Отмена», Esc, or once saved, finished or resumed. */
  onClose: () => void;
}

/**
 * «Изменить» of a Course: the form of «Новое занятие» without who is taught and what was already
 * paid. It shows the last version of the schedule, one still to come with its day «Действует с».
 * Other weekdays than those in force today ask for that day, today unless changed, up to a year
 * ahead; those in force again undo what was to come (`scheduleChange`). «Готово» saves only what
 * was changed here. A finished Course has no schedule to change. At the bottom «Завершить занятие»,
 * or «Возобновить занятие» of a finished one, at once and without the other changes made here, and
 * «Удалить занятие», which asks first.
 */
export function EditCourseSheet({
  course,
  save,
  finish,
  resume,
  remove,
  onClose,
}: EditCourseSheetProps) {
  const { t } = useTranslation();
  const today = dayOf(useNow());
  const isFinished = course.finishedDay !== null;
  const [{ opened, openedDay }] = useState(() => {
    const last = lastSchedule(course.schedules);
    return {
      opened: courseInput({ ...course, weekdays: last?.weekdays ?? [] }),
      // Set while that version is still to come.
      openedDay: last !== undefined && last.appliesFrom > today ? last.appliesFrom : undefined,
    };
  });
  const [input, setInput] = useState(opened);
  // `undefined` until the Member picks a day: the earliest one, also after midnight.
  const [pickedDay, setPickedDay] = useState(openedDay);
  const [fieldErrors, setFieldErrors] = useState<FieldMessages<CourseField>>({});
  const otherWeekdays = !sameWeekdays(input.weekdays, opened.weekdays);
  const withDay =
    !sameWeekdays(input.weekdays, course.weekdays) || (openedDay !== undefined && !otherWeekdays);

  async function done() {
    const now = dayOf(new Date());
    const appliesFrom = pickedDay ?? earliestScheduleDay(course, now);
    const newSchedule = !isFinished && (otherWeekdays || pickedDay !== openedDay);
    const errors: FieldMessages<CourseField> = inputErrors(input);
    if (newSchedule && withDay) {
      if (appliesFrom === '') errors.appliesFrom = fieldMessageKey('required');
      else if (!isScheduleDay(appliesFrom, course, now)) {
        errors.appliesFrom = 'lessons.appliesFromInvalid';
      }
    }
    setFieldErrors(errors);
    if (Object.keys(errors).length > 0) return;

    await save({
      details: changedDetails(detailsOf(opened), detailsOf(input)),
      ...(newSchedule && {
        schedule: scheduleChange(
          course.schedules,
          openedDay,
          { appliesFrom, weekdays: input.weekdays },
          now,
        ),
      }),
    });
    onClose();
  }

  return (
    <Sheet
      open
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
      title={t('lessons.course')}
      onDone={() => void done()}
    >
      <Sections>
        <CourseFields
          input={input}
          onChange={setInput}
          fieldErrors={fieldErrors}
          noSchedule={isFinished}
          appliesFrom={
            withDay && (
              <DateRow
                label={t('lessons.appliesFrom')}
                name="appliesFrom"
                value={pickedDay ?? earliestScheduleDay(course, today)}
                onChange={setPickedDay}
              />
            )
          }
        />
        <GroupedSection>
          <ListRow
            accent
            title={isFinished ? t('lessons.resume') : t('lessons.finish')}
            onClick={() => {
              void (isFinished ? resume() : finish());
              onClose();
            }}
          />
          <ConfirmRow
            title={t('lessons.delete')}
            confirm={{
              title: t('lessons.confirmDelete', { name: course.name }),
              message: t('lessons.deleteTakesAll'),
              action: t('ui.delete'),
            }}
            onConfirm={remove}
          />
        </GroupedSection>
      </Sections>
    </Sheet>
  );
}

/** Only the fields that differ, so a change the other Member made meanwhile to another stays. */
function changedDetails(before: SharedDetails, after: SharedDetails): Partial<SharedDetails> {
  return Object.fromEntries(
    Object.entries(after).filter(
      ([field, value]) => before[field as keyof SharedDetails] !== value,
    ),
  );
}
