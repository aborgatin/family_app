import { useEffect, useState } from 'react';

/**
 * Now by the device's clock, for a screen that shows today and may stay open for days: a new value
 * at midnight, and when the app comes back to the foreground (iOS stops timers in the background).
 * Between those it stays as it was.
 */
export function useNow(): Date {
  const [now, setNow] = useState(() => new Date());

  useEffect(() => {
    function update() {
      setNow(new Date());
    }
    const midnight = new Date(now.getFullYear(), now.getMonth(), now.getDate() + 1);
    const timer = setTimeout(update, midnight.getTime() - Date.now());
    document.addEventListener('visibilitychange', update);
    return () => {
      clearTimeout(timer);
      document.removeEventListener('visibilitychange', update);
    };
  }, [now]);

  return now;
}
