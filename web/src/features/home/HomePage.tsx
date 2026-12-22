import { Fragment, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { ChildrenCards } from '@/features/children';
import { useGoalHome, useGoalsSwitch } from '@/features/goals';
import { useAwaitingIdeasCount } from '@/features/ideas';
import { PinnedSection } from '@/features/lists';
import { SETTINGS_PATH } from '@/features/settings';
import { Link, NewYear, openedFrom, Page, Sections, Tile, TileGrid } from '@/shared/ui';
import { useHomeBlocks, type HomeBlockId } from './homeBlocks';
import { HOME_PATH, HOME_CHOICES_PATH } from './homePaths';
import type { ModuleId } from './modules';
import { useDaysToNewYear } from './newYear';
import { TodaySection } from './TodaySection';
import { useModules } from './useModules';

/**
 * Home («Семья»): the Children as cards, always on top, then the Home blocks this Member shows, in
 * their order (`useHomeBlocks`): «Разделы» (a tile per Module this Member shows), «Сегодня»
 * (`TodaySection`) and «Закреплённые», the Lists this Member pinned. Settings (and logging out)
 * behind the gear; the app's `tabBar` at the bottom. Around New Year it is dressed for it (`NewYear`), with the days
 * left, then the greeting, under the title.
 */
export function HomePage({ tabBar }: { tabBar: ReactNode }) {
  const { t } = useTranslation();
  const { enabled } = useGoalsSwitch();
  const { items: blocks } = useHomeBlocks();
  const daysToNewYear = useDaysToNewYear();
  const newYear = daysToNewYear !== undefined;
  const contents: Record<HomeBlockId, ReactNode> = {
    modules: <ModuleTiles />,
    today: <TodaySection />,
    pinned: <PinnedSection goalsEnabled={enabled} useGoalHome={useGoalHome} />,
  };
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
          {blocks
            ?.filter((block) => block.shown)
            .map(({ id }) => (
              <Fragment key={id}>{contents[id]}</Fragment>
            ))}
        </Sections>
      </NewYear>
    </Page>
  );
}

/**
 * «Разделы»: the Modules this Member shows, in their order, the upcoming ones greyed; «Идеи» counts
 * this Member's Ideas awaiting their answer. «Изменить» opens the screen that picks them. Nothing
 * at all, the header included, while every Module is hidden (Settings is the way back), and until
 * the first local read. A device no pull has reached yet shows the defaults.
 */
function ModuleTiles() {
  const { t } = useTranslation();
  const { items: modules } = useModules();
  const awaiting = useAwaitingIdeasCount();
  /** The count on a module's tile, by its id. */
  const badges: Partial<Record<ModuleId, { count: number; label: string }>> = {
    ideas: { count: awaiting, label: t('ideas.awaitingCount', { count: awaiting }) },
  };
  const shown = modules?.filter((module) => module.shown) ?? [];
  if (shown.length === 0) return null;
  return (
    <TileGrid
      header={t('home.sections')}
      action={{
        label: t('ui.edit'),
        to: HOME_CHOICES_PATH,
        state: openedFrom({ to: HOME_PATH, title: t('app.name') }),
      }}
    >
      {shown.map((module) => {
        const badge = badges[module.id];
        return (
          <Tile
            key={module.id}
            label={t(module.label)}
            icon={module.icon}
            color={module.color}
            {...(module.state === 'upcoming'
              ? { soon: t(module.soon) }
              : { to: module.path, ...(badge !== undefined && badge.count > 0 && { badge }) })}
          />
        );
      })}
    </TileGrid>
  );
}
