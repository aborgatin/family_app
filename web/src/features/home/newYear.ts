import { useEffect, useState } from 'react';
import { dayOf, daysFromToday, localDay } from '@/shared/dates';

/**
 * The days left to New Year while Home is dressed for it, 15 December to 14 January: 17 to 1 before
 * it, 0 from 1 January on; `undefined` for the rest of the year.
 */
export function daysToNewYear(now: Date): number | undefined {
  const month = now.getMonth() + 1;
  const day = now.getDate();
  if (month === 1 && day <= 14) return 0;
  if (month === 12 && day >= 15) {
    return daysFromToday(`${String(now.getFullYear() + 1)}-01-01`, now);
  }
  return undefined;
}

/**
 * `daysToNewYear` today, kept right while Home stays open: it changes at midnight, and when the app
 * comes back to the foreground (iOS stops timers in the background).
 */
export function useDaysToNewYear(): number | undefined {
  const [today, setToday] = useState(() => dayOf(new Date()));

  useEffect(() => {
    function update() {
      setToday(dayOf(new Date()));
    }
    const now = new Date();
    const midnight = new Date(now.getFullYear(), now.getMonth(), now.getDate() + 1);
    const timer = setTimeout(update, midnight.getTime() - now.getTime());
    document.addEventListener('visibilitychange', update);
    return () => {
      clearTimeout(timer);
      document.removeEventListener('visibilitychange', update);
    };
  }, [today]);

  return daysToNewYear(localDay(today));
}
