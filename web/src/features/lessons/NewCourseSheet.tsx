import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useSession } from '@/features/auth';
import { useChildren } from '@/features/children';
import type { FieldMessages } from '@/shared/api';
import { Sections, SelectRow, Sheet, StepperRow } from '@/shared/ui';
import { CourseFields, type CourseField } from './CourseFields';
import { detailsOf, inputErrors, NEW_COURSE_INPUT } from './courseInput';
import { MOST_LESSONS } from './lessonLimits';
import type { NewCourse } from './useCourses';

/** «Кто занимается» until someone is chosen. */
const NOBODY = '';

interface NewCourseSheetProps {
  /** The new Course's id, made once when the sheet opened (S3). */
  id: string;
  /** The Child chosen in «Кто занимается» as the sheet opens; nobody without it. */
  childId?: string;
  /** Saves the Course in the local store and the Outbox; resolves at once, offline too. */
  create: (id: string, course: NewCourse) => Promise<unknown>;
  /** Closes the sheet: after «Отмена», Esc, or once saved. */
  onClose: () => void;
}

/**
 * «Новое занятие»: `CourseFields` with «Кто занимается» (a Child or the Member themselves),
 * required as the name is, and the Lessons already paid for (below zero: owed). The Package is 8
 * Lessons and no sum unless changed. Saved only with «Готово».
 */
export function NewCourseSheet({ id, childId, create, onClose }: NewCourseSheetProps) {
  const { t } = useTranslation();
  const member = useSession().session.member;
  const children = useChildren().load;
  const [input, setInput] = useState(NEW_COURSE_INPUT);
  const [person, setPerson] = useState(childId ?? NOBODY);
  const [alreadyPaid, setAlreadyPaid] = useState(0);
  const [fieldErrors, setFieldErrors] = useState<FieldMessages<CourseField>>({});

  async function done() {
    const errors: FieldMessages<CourseField> = inputErrors(input);
    if (person === NOBODY) errors.person = 'lessons.personRequired';
    setFieldErrors(errors);
    if (Object.keys(errors).length > 0) return;

    await create(id, {
      ...detailsOf(input),
      person: person === member?.id ? { memberId: person } : { childId: person },
      weekdays: input.weekdays,
      alreadyPaid,
    });
    onClose();
  }

  return (
    <Sheet
      open
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
      title={t('lessons.add')}
      onDone={() => void done()}
    >
      <Sections>
        <CourseFields
          input={input}
          onChange={setInput}
          fieldErrors={fieldErrors}
          person={
            <SelectRow
              label={t('lessons.person')}
              name="person"
              options={[
                { value: NOBODY, label: t('lessons.choosePerson') },
                ...(children.status === 'ready' ? children.value : []).map((child) => ({
                  value: child.id,
                  label: child.name,
                })),
                ...(member === null ? [] : [{ value: member.id, label: member.displayName }]),
              ]}
              value={person}
              onChange={setPerson}
            />
          }
          alreadyPaid={
            <StepperRow
              label={t('lessons.alreadyPaid')}
              value={alreadyPaid}
              min={-MOST_LESSONS}
              max={MOST_LESSONS}
              onChange={setAlreadyPaid}
              lessLabel={t('lessons.lessLessons')}
              moreLabel={t('lessons.moreLessons')}
            />
          }
        />
      </Sections>
    </Sheet>
  );
}
