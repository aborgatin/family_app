import i18next from 'i18next';
import { initReactI18next } from 'react-i18next';
import ru from './locales/ru.json';
import errorTexts from './locales/ru.errors.json';

export const defaultNS = 'translation';

/**
 * The only resource bundle; its shape types every `t()` key (see i18next.d.ts). The texts of error
 * codes are in a file of their own because the backend reads them too: a new text of a screen then
 * doesn't run its tests.
 */
export const resources = { ru: { [defaultNS]: { ...ru, ...errorTexts } } } as const;

void i18next.use(initReactI18next).init({
  lng: 'ru',
  fallbackLng: 'ru',
  defaultNS,
  resources,
  initAsync: false,
  interpolation: { escapeValue: false },
});

export { i18next as i18n };
