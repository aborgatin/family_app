import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { IconSquare, SelectRow } from '@/shared/ui';
import { readThemeChoice, storeThemeChoice, type ThemeChoice } from './themeChoice';

/**
 * «Тема» on Settings: «Авто / Светлая / Тёмная» for this device, chosen right in the row. Applied at
 * once by the theme script in index.html (docs/design.md "Theme"); nothing goes to the server.
 */
export function ThemeRow() {
  const { t } = useTranslation();
  const [choice, setChoice] = useState<ThemeChoice>(readThemeChoice);
  const options = [
    { value: 'auto', label: t('settings.appearance.auto') },
    { value: 'light', label: t('settings.appearance.light') },
    { value: 'dark', label: t('settings.appearance.dark') },
  ] as const;

  return (
    <SelectRow
      name="theme"
      leading={<IconSquare icon="sunMoon" color="indigo" />}
      label={t('settings.appearance.theme')}
      options={options}
      value={choice}
      onChange={(value) => {
        storeThemeChoice(value);
        setChoice(value);
      }}
    />
  );
}
