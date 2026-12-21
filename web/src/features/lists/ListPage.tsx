import { useTranslation } from 'react-i18next';
import { Navigate } from 'react-router';
import { Link, Page, Sections } from '@/shared/ui';
import { ItemsSection } from './ItemsSection';
import { ListMissing, useRouteList } from './ListMissing';
import { listSettingsPath } from './listPaths';
import type { GoalHome } from './useGoalLists';
import { useListBack, useListOrigin } from './useListBack';
import { useLists } from './useLists';

interface ListPageProps {
  /** Path of Home, where the screen goes back to when opened from there. */
  homePath: string;
  /** A Goal list's Goal page, which stands for its List screen. */
  useGoalHome: GoalHome;
}

/**
 * The List screen (`/lists/:id`): the List's name as the large title and its Items
 * (`ItemsSection`); the gear opens «Настройки списка». It goes back to where it was opened from,
 * Home or «Списки» («Списки» when opened directly), a Child list's to the Child page
 * (`useListBack`). A List that disappears while open says so. A Goal list has no
 * List screen: its Goal page shows its Items, so the screen goes there (where an Item's screen
 * goes back to as well). Data only through `useLists()`.
 */
export function ListPage({ homePath, useGoalHome }: ListPageProps) {
  const { t } = useTranslation();
  const { load } = useLists();
  const list = useRouteList(load);
  const back = useListBack(list, homePath);
  const origin = useListOrigin();
  const goalHome = useGoalHome(list?.goalId ?? undefined);

  if (list === undefined) {
    return <ListMissing load={load} homePath={homePath} />;
  }
  if (goalHome !== undefined) {
    return <Navigate to={goalHome.to} replace />;
  }
  return (
    <Page
      title={list.name}
      back={back}
      actions={
        <Link
          to={listSettingsPath(list.id)}
          state={origin}
          icon="settings"
          label={t('lists.settings')}
        />
      }
    >
      <Sections>
        <ItemsSection list={list} />
      </Sections>
    </Page>
  );
}
