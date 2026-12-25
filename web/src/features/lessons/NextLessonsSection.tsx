import { useTranslation } from 'react-i18next';
import { GroupedSection, ListRow } from '@/shared/ui';
import { lessonKey, type Lesson } from './courseLessons';
import { movedLine, nextLessonDay } from './lessonTexts';

interface NextLessonsSectionProps {
  /** The nearest first (`courseLessons`). */
  lessons: readonly Lesson[];
  /** A tap on a Lesson. */
  onOpenLesson: (lesson: Lesson) => void;
  /** «Добавить урок»; without it the row isn't there. */
  onAdd?: () => void;
}

/**
 * «Ближайшие уроки» of a Course, as given, a cancelled one with «отменён», a moved one with the day
 * it was moved from; each opens its sheet. Then «Добавить урок», the only row without Lessons.
 */
export function NextLessonsSection({ lessons, onOpenLesson, onAdd }: NextLessonsSectionProps) {
  const { t } = useTranslation();
  return (
    <GroupedSection header={t('lessons.next')}>
      {lessons.map((lesson) => (
        <ListRow
          key={lessonKey(lesson)}
          title={nextLessonDay(t, lesson.day)}
          subtitle={movedLine(t, lesson)}
          wrapSubtitle="words"
          value={lesson.cancelled === true ? t('lessons.cancelled') : undefined}
          onClick={() => {
            onOpenLesson(lesson);
          }}
        />
      ))}
      {onAdd !== undefined && <ListRow title={t('lessons.addLesson')} accent onClick={onAdd} />}
    </GroupedSection>
  );
}
