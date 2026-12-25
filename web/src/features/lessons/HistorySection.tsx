import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useFamilyMembers } from '@/features/members';
import { useNow } from '@/shared/clock';
import { GroupedSection, ListRow } from '@/shared/ui';
import type { HistoryEntry } from './courseHistory';
import type { CoursePayment } from './courseRows';
import { pastDay, paymentLine } from './lessonTexts';

/** The most entries shown before «Показать все». */
const MOST_ENTRIES = 10;

interface HistorySectionProps {
  /** Newest first (`courseHistory`). */
  entries: readonly HistoryEntry[];
  /** A tap on a Payment. */
  onOpenPayment: (payment: CoursePayment) => void;
}

/**
 * «История» of a Course, as given: its past Lessons, each with the paid one it used up («−1»), and
 * its Payments («+8», «Отметил Саша · 120 €»), which open. The last `MOST_ENTRIES`, and «Показать
 * все», which opens the rest in place until the Member leaves the screen. Not on the screen without
 * any.
 */
export function HistorySection({ entries, onOpenPayment }: HistorySectionProps) {
  const { t } = useTranslation();
  const now = useNow();
  const members = useFamilyMembers();
  const [showAll, setShowAll] = useState(false);
  if (entries.length === 0) return null;

  function row(entry: HistoryEntry) {
    const title = pastDay(t, entry.day, now);
    switch (entry.kind) {
      case 'lesson':
        return <ListRow key={`lesson:${entry.day}`} title={title} value={t('lessons.used')} />;
      case 'payment':
        return (
          <ListRow
            key={entry.payment.id}
            title={title}
            subtitle={paymentLine(t, entry.payment, members)}
            wrapSubtitle="words"
            value={t('lessons.paid', { number: entry.payment.lessons })}
            onClick={() => {
              onOpenPayment(entry.payment);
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
