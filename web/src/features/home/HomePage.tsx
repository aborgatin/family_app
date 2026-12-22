import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { ChildrenCards } from '@/features/children';
import { useGoalHome, useGoalsSwitch } from '@/features/goals';
import { useAwaitingIdeasCount } from '@/features/ideas';
import { PinnedSection } from '@/features/lists';
import { SETTINGS_PATH } from '@/features/settings';
import { Link, NewYear, Page, Sections, Tile, TileGrid } from '@/shared/ui';
import { MODULES, type ModuleId } from './modules';
import { useDaysToNewYear } from './newYear';
import { TodaySection } from './TodaySection';

/**
 * Home («Семья»): the Children as cards, «Разделы» (a tile per module, the upcoming ones greyed),
 * «Сегодня» (`TodaySection`), then «Закреплённые», the Lists this Member pinned. Settings (and logging out) behind the gear;
 * the app's `tabBar` at the bottom. Around New Year it is dressed for it (`NewYear`), with the days
 * left, then the greeting, under the title.
 */
export function HomePage({ tabBar }: { tabBar: ReactNode }) {
  const { t } = useTranslation();
  const { enabled } = useGoalsSwitch();
  const daysToNewYear = useDaysToNewYear();
  const newYear = daysToNewYear !== undefined;
  return (
    <Page
      title={t('app.name')}
      {...(newYear && {
        subtitle:
          daysToNewYear === 0
            ? t('home.newYear.greeting')
            : t('home.newYear.daysLeft', { count: daysToNewYear }),
      })}
      tabBar={tabBar}
      actions={<Link to={SETTINGS_PATH} icon="settings" label={t('settings.title')} />}
    >
      <NewYear on={newYear}>
        <Sections>
          <ChildrenCards />
          <ModuleTiles />
          <TodaySection />
          <PinnedSection goalsEnabled={enabled} useGoalHome={useGoalHome} />
        </Sections>
      </NewYear>
    </Page>
  );
}

/** «Разделы»: `MODULES` as tiles; «Идеи» counts this Member's Ideas awaiting their answer. */
function ModuleTiles() {
  const { t } = useTranslation();
  const awaiting = useAwaitingIdeasCount();
  /** The count on a module's tile, by its id. */
  const badges: Partial<Record<ModuleId, { count: number; label: string }>> = {
    ideas: { count: awaiting, label: t('ideas.awaitingCount', { count: awaiting }) },
  };
  return (
    <TileGrid header={t('home.sections')}>
      {MODULES.map((module) => {
        const badge = badges[module.id];
        return (
          <Tile
            key={module.id}
            label={t(module.label)}
            icon={module.icon}
            color={module.color}
            {...('soon' in module
              ? { soon: t(module.soon) }
              : { to: module.path, ...(badge !== undefined && badge.count > 0 && { badge }) })}
          />
        );
      })}
    </TileGrid>
  );
}
