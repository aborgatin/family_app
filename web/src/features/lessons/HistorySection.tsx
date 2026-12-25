import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useNow } from '@/shared/clock';
import { GroupedSection, ListRow } from '@/shared/ui';
import type { Lesson } from './courseLessons';
import { pastLessonDay } from './lessonTexts';

/** The most entries shown before «Показать все». */
const MOST_ENTRIES = 10;

/**
 * «История» of a Course: its past Lessons as given, newest first, each with the paid one it used
 * up («−1»). The last `MOST_ENTRIES`, and «Показать все», which opens the rest in place until the
 * Member leaves the screen. Not on the screen without any.
 */
export function HistorySection({ lessons }: { lessons: readonly Lesson[] }) {
  const { t } = useTranslation();
  const now = useNow();
  const [showAll, setShowAll] = useState(false);
  if (lessons.length === 0) return null;
  return (
    <GroupedSection header={t('lessons.history')}>
      {(showAll ? lessons : lessons.slice(0, MOST_ENTRIES)).map(({ day }) => (
        <ListRow key={day} title={pastLessonDay(t, day, now)} value={t('lessons.used')} />
      ))}
      {!showAll && lessons.length > MOST_ENTRIES && (
        <ListRow
          title={t('lessons.showAll')}
          accent
          onClick={() => {
            setShowAll(true);
          }}
        />
      )}
    </GroupedSection>
  );
}
