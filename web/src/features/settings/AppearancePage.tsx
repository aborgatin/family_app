import { useTranslation } from 'react-i18next';
import { GroupedSection, IconSquare, ListRow, Page, Sections } from '@/shared/ui';
import { NewYearRow } from './NewYearRow';
import { SETTINGS_PATH } from './settingsPaths';
import { ThemeRow } from './ThemeRow';

interface AppearancePageProps {
  /** Path of the screen «Главный экран» (`features/home`, which imports this feature). */
  homeChoicesPath: string;
}

/** Settings «Оформление»: «Главный экран», then «Тема» and «Новогодний режим» of this device. */
export function AppearancePage({ homeChoicesPath }: AppearancePageProps) {
  const { t } = useTranslation();
  return (
    <Page
      title={t('settings.appearance.title')}
      back={{ to: SETTINGS_PATH, title: t('settings.title') }}
    >
      <Sections>
        <GroupedSection label={t('settings.appearance.title')}>
          <ListRow
            leading={<IconSquare icon="home" color="green" />}
            title={t('home.choices.title')}
            to={homeChoicesPath}
          />
          <ThemeRow />
          <NewYearRow />
        </GroupedSection>
      </Sections>
    </Page>
  );
}
