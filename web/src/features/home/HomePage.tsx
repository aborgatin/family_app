import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { ChildrenCards } from '@/features/children';
import { useGoalHome, useGoalsSwitch } from '@/features/goals';
import { useAwaitingIdeasCount } from '@/features/ideas';
import { PinnedSection } from '@/features/lists';
import { SETTINGS_PATH } from '@/features/settings';
import { Link, Page, Sections, Tile, TileGrid } from '@/shared/ui';
import { MODULES, type ModuleId } from './modules';

/**
 * Home («Семья»): the Children as cards, «Разделы» (a tile per module, the upcoming ones greyed),
 * then «Закреплённые», the Lists this Member pinned. Settings (and logging out) behind the gear;
 * the app's `tabBar` at the bottom.
 */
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
        <ModuleTiles />
        <PinnedSection goalsEnabled={enabled} useGoalHome={useGoalHome} />
      </Sections>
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
