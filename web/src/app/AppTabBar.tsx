import { useTranslation } from 'react-i18next';
import { HOME_PATH } from '@/features/home';
import { LISTS_PATH } from '@/features/lists';
import { TabBar } from '@/shared/ui';

/** The app's tab bar, «Главная» and «Списки»: rendered by those two screens only. */
export function AppTabBar() {
  const { t } = useTranslation();
  return (
    <TabBar
      label={t('tabs.label')}
      tabs={[
        { to: HOME_PATH, label: t('tabs.home'), icon: 'home' },
        { to: LISTS_PATH, label: t('tabs.lists'), icon: 'lists' },
      ]}
    />
  );
}
