import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useFamilyMembers } from '@/features/members';
import { useNow } from '@/shared/clock';
import { GroupedSection, ListRow } from '@/shared/ui';
import type { HistoryEntry } from './courseHistory';
import { lessonKey, type Lesson } from './courseLessons';
import type { CourseBreak, CoursePayment } from './courseRows';
import { endedBreakText, movedLine, pastDay, pastValue, paymentLine } from './lessonTexts';

/** The most entries shown before «Показать все». */
const MOST_ENTRIES = 10;

interface HistorySectionProps {
  /** Newest first (`courseHistory`). */
  entries: readonly HistoryEntry[];
  /** A tap on a Lesson. */
  onOpenLesson: (lesson: Lesson) => void;
  /** A tap on a Payment. */
  onOpenPayment: (payment: CoursePayment) => void;
  /** A tap on an ended Break. */
  onOpenBreak: (ended: CourseBreak) => void;
}

/**
 * «История» of a Course, as given: its past Lessons, each with the paid one it used up («−1»), or
 * «отменён», and the day it was moved from, its Payments («+8», «Отметил Саша · 120 €») and its
 * ended Breaks («Перерыв, 2–10 января», which change no count). Each opens its sheet. The last
 * `MOST_ENTRIES`, and «Показать все», which opens the rest in place until the Member leaves the
 * screen. Not on the screen without any.
 */
export function HistorySection({
  entries,
  onOpenLesson,
  onOpenPayment,
  onOpenBreak,
}: HistorySectionProps) {
  const { t } = useTranslation();
  const now = useNow();
  const members = useFamilyMembers();
  const [showAll, setShowAll] = useState(false);
  if (entries.length === 0) return null;

  function row(entry: HistoryEntry) {
    switch (entry.kind) {
      case 'lesson':
        return (
          <ListRow
            key={`lesson:${lessonKey(entry.lesson)}`}
            title={pastDay(t, entry.day, now)}
            subtitle={movedLine(t, entry.lesson)}
            wrapSubtitle="words"
            value={pastValue(t, entry.lesson)}
            onClick={() => {
              onOpenLesson(entry.lesson);
            }}
          />
        );
      case 'payment':
        return (
          <ListRow
            key={entry.payment.id}
            title={pastDay(t, entry.day, now)}
            subtitle={paymentLine(t, entry.payment, members)}
            wrapSubtitle="words"
            value={t('lessons.paid', { number: entry.payment.lessons })}
            onClick={() => {
              onOpenPayment(entry.payment);
            }}
          />
        );
      case 'break':
        return (
          <ListRow
            key={entry.ended.id}
            title={endedBreakText(t, entry.ended, now)}
            wrapTitle
            onClick={() => {
              onOpenBreak(entry.ended);
            }}
          />
        );
    }
  }

  return (
    <GroupedSection header={t('lessons.history')}>
      {(showAll ? entries : entries.slice(0, MOST_ENTRIES)).map(row)}
      {!showAll && entries.length > MOST_ENTRIES && (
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
