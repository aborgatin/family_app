import { useTranslation } from 'react-i18next';
import { GroupedSection, ListRow } from '@/shared/ui';
import { lessonKey, type Lesson, type UpcomingLesson } from './courseLessons';
import { movedLine, nextLessonDay } from './lessonTexts';

interface NextLessonsSectionProps {
  /** The nearest first (`upcomingLessons`). */
  lessons: readonly UpcomingLesson[];
  /** «Показать ещё»; without it the row isn't there. */
  onShowMore?: (() => void) | undefined;
  /** A tap on a Lesson. */
  onOpenLesson: (lesson: Lesson) => void;
  /** «Добавить урок»; without it the row isn't there. */
  onAdd?: () => void;
}

/**
 * «Ближайшие уроки» of a Course, as given, a paid one with a green «оплачен», a cancelled one with
 * «отменён», a moved one with the day it was moved from; each opens its sheet. Then «Показать ещё»
 * and «Добавить урок», the only row without Lessons.
 */
export function NextLessonsSection({
  lessons,
  onOpenLesson,
  onShowMore,
  onAdd,
}: NextLessonsSectionProps) {
  const { t } = useTranslation();
  return (
    <GroupedSection header={t('lessons.next')}>
      {lessons.map(({ lesson, paid }) => (
        <ListRow
          key={lessonKey(lesson)}
          title={nextLessonDay(t, lesson.day)}
          subtitle={movedLine(t, lesson)}
          wrapSubtitle="words"
          value={
            lesson.cancelled === true
              ? t('lessons.cancelled')
              : paid
                ? t('lessons.paidFor')
                : undefined
          }
          valueTone={paid ? 'positive' : undefined}
          onClick={() => {
            onOpenLesson(lesson);
          }}
        />
      ))}
      {onShowMore !== undefined && (
        <ListRow title={t('lessons.showMore')} accent onClick={onShowMore} />
      )}
      {onAdd !== undefined && <ListRow title={t('lessons.addLesson')} accent onClick={onAdd} />}
    </GroupedSection>
  );
}
