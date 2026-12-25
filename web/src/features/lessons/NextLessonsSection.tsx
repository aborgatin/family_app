import { useTranslation } from 'react-i18next';
import { GroupedSection, ListRow } from '@/shared/ui';
import type { Lesson } from './courseLessons';
import { nextLessonDay } from './lessonTexts';

/** «Ближайшие уроки» of a Course, the nearest first; not on the screen without any. */
export function NextLessonsSection({ lessons }: { lessons: readonly Lesson[] }) {
  const { t } = useTranslation();
  if (lessons.length === 0) return null;
  return (
    <GroupedSection header={t('lessons.next')}>
      {lessons.map(({ day }) => (
        <ListRow key={day} title={nextLessonDay(t, day)} />
      ))}
    </GroupedSection>
  );
}
