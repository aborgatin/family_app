import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { ChildrenCards } from '@/features/children';
import { GoalsRow, useGoalHome, useGoalsSwitch } from '@/features/goals';
import { IdeasRow } from '@/features/ideas';
import { PinnedSection } from '@/features/lists';
import { MedicalCardRow } from '@/features/medical';
import { SETTINGS_PATH } from '@/features/settings';
import { Link, Page, Sections } from '@/shared/ui';

/** Home («Семья»): the Children as tiles, «Медкарта» (the Member's own card), «Цели и сферы» while the Goals switch is on, «Идеи», then «Закреплённые», the Lists this Member pinned. Settings (and logging out) behind the gear; the app's `tabBar` at the bottom. */
export function HomePage({ tabBar }: { tabBar: ReactNode }) {
  const { t } = useTranslation();
  const { enabled } = useGoalsSwitch();
  return (
    <Page
      title={t('app.name')}
      tabBar={tabBar}
      actions={<Link to={SETTINGS_PATH} icon="settings" label={t('settings.title')} />}
    >
      <Sections>
        <ChildrenCards />
        <MedicalCardRow />
        <GoalsRow />
        <IdeasRow />
        <PinnedSection goalsEnabled={enabled} useGoalHome={useGoalHome} />
      </Sections>
    </Page>
  );
}
