import { useTranslation } from 'react-i18next';
import { dayOf, daysFromToday, shortDay, timeOf } from '@/shared/dates';

/**
 * A moment as Settings «Ассистенты» writes it, by its day and time on this device: «сегодня»,
 * «вчера» or «12 дек.», and «18:20». `key` puts them together, e.g. «{{day}} в {{time}}».
 */
export function useMomentText(key: 'assistants.settings.lastCall' | 'assistants.actions.at') {
  const { t } = useTranslation();
  return (iso: string) => {
    const moment = new Date(iso);
    const now = new Date();
    const offset = daysFromToday(dayOf(moment), now);
    const day =
      offset === 0
        ? t('assistants.settings.today')
        : offset === -1
          ? t('assistants.settings.yesterday')
          : shortDay(moment, now);
    return t(key, { day, time: timeOf(moment) });
  };
}
