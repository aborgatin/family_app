import { useState } from 'react';
import { useNow } from '@/shared/clock';
import { daysFromToday } from '@/shared/dates';
import { deviceValue } from '@/shared/deviceStorage';

/**
 * The period («season-2027», «rest-2027») in which this device's Member flipped «Новогодний режим»
 * against the calendar. Any other period's value no longer counts, so a choice lasts until the
 * season next starts or ends.
 */
const flippedIn = deviceValue('family-app.new-year');

/** The season, 15 December to 14 January, or the rest of the year, named by its (new) year. */
function periodOf(now: Date): { inSeason: boolean; id: string } {
  const year = now.getFullYear();
  const month = now.getMonth() + 1;
  const day = now.getDate();
  if (month === 12 && day >= 15) return { inSeason: true, id: `season-${String(year + 1)}` };
  if (month === 1 && day <= 14) return { inSeason: true, id: `season-${String(year)}` };
  return { inSeason: false, id: `rest-${String(year)}` };
}

/** The days left to the next New Year; 0 from 1 to 14 January, while Home greets with it. */
function daysToNewYear(now: Date): number {
  if (now.getMonth() === 0 && now.getDate() <= 14) return 0;
  return daysFromToday(`${String(now.getFullYear() + 1)}-01-01`, now);
}

/**
 * «Новогодний режим» on this device: on in the season and off the rest of the year by itself, unless
 * switched by hand. Kept right while the screen stays open (`useNow`).
 */
export function useNewYearMode() {
  const now = useNow();
  const [flipped, setFlipped] = useState(() => flippedIn.read());
  const { inSeason, id } = periodOf(now);
  return {
    on: flipped === id ? !inSeason : inSeason,
    daysLeft: daysToNewYear(now),
    setOn: (on: boolean) => {
      const next = on === inSeason ? null : id;
      flippedIn.write(next);
      setFlipped(next);
    },
  };
}
