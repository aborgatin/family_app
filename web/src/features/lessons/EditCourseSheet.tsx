import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { fieldMessageKey, type FieldMessages } from '@/shared/api';
import { useNow } from '@/shared/clock';
import { dayOf, dayParts } from '@/shared/dates';
import { ConfirmRow, DateRow, GroupedSection, Sections, Sheet } from '@/shared/ui';
import { CourseFields, type CourseField } from './CourseFields';
import { courseInput, detailsOf, inputErrors, type SharedDetails } from './courseInput';
import { lastSchedule, sameWeekdays, scheduleChange } from './scheduleChange';
import type { CourseChanges, ShownCourse } from './useCourses';

interface EditCourseSheetProps {
  /** The Course as it was when the sheet opened fills the form. */
  course: ShownCourse;
  /** Saves the changes in the local store and the Outbox; resolves at once, offline too. */
  save: (changes: CourseChanges) => Promise<unknown>;
  /** Deletes the Course; the screen goes where its back link does. */
  remove: () => void;
  /** Closes the sheet: after «Отмена», Esc, or once saved. */
  onClose: () => void;
}

/**
 * «Изменить» of a Course: the form of «Новое занятие» without who is taught and what was already
 * paid. It shows the last version of the schedule, one still to come with its day «Действует с».
 * Other weekdays than those in force today ask for that day, today unless changed, up to a year
 * ahead; those in force again undo what was to come (`scheduleChange`). «Готово» saves only what
 * was changed here. At the bottom «Удалить занятие», which
 * asks first.
 */
export function EditCourseSheet({ course, save, remove, onClose }: EditCourseSheetProps) {
  const { t } = useTranslation();
  const today = dayOf(useNow());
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

  /** Today; the first day of a Course made on a device whose calendar is a day ahead. */
  const earliest = (now: string) => (now < course.firstDay ? course.firstDay : now);

  async function done() {
    const now = dayOf(new Date());
    const appliesFrom = pickedDay ?? earliest(now);
    const newSchedule = otherWeekdays || pickedDay !== openedDay;
    const errors: FieldMessages<CourseField> = inputErrors(input);
    if (newSchedule && withDay) {
      if (appliesFrom === '') errors.appliesFrom = fieldMessageKey('required');
      else if (appliesFrom < earliest(now) || appliesFrom > yearAfter(now)) {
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
          appliesFrom={
            withDay && (
              <DateRow
                label={t('lessons.appliesFrom')}
                name="appliesFrom"
                value={pickedDay ?? earliest(today)}
                onChange={setPickedDay}
              />
            )
          }
        />
        <GroupedSection>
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

/** The same day a year later. After 29 February it is one that doesn't exist: 28 is the last. */
function yearAfter(day: string): string {
  return `${String(dayParts(day).year + 1)}${day.slice(4)}`;
}
