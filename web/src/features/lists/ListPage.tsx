import type { ComponentType } from 'react';
import { useTranslation } from 'react-i18next';
import { Navigate, useNavigate } from 'react-router';
import { NavMenu, Page, Sections } from '@/shared/ui';
import { ItemsSection } from './ItemsSection';
import { ListMissing, useRouteList } from './ListMissing';
import type { GoalHome } from './useGoalLists';
import { useListBack } from './useListBack';
import { useListMenu } from './useListMenu';
import { useLists } from './useLists';

interface ListPageProps {
  /** Path of Home, where the screen goes back to when opened from there. */
  homePath: string;
  /** A Goal list's Goal page, which stands for its List screen. */
  useGoalHome: GoalHome;
  /** What stands above a Shopping list's Items, from a feature this one knows nothing of. */
  aboveShoppingList?: ComponentType<{ listId: string }>;
}

/**
 * The List screen (`/lists/:id`): the List's name as the large title and its Items
 * (`ItemsSection`); its «⋯» is the List menu (`useListMenu`). It goes back to where it was
 * opened from, Home or «Списки» («Списки» when opened directly), a Child list's to the Child page
 * (`useListBack`), and there too once the List is deleted, replacing the history entry. A List
 * that disappears while open says so. A Goal list has no List screen: its Goal page shows its
 * Items, so the screen goes there (where an Item's screen goes back to as well). Data only through
 * `useLists()`.
 */
export function ListPage({ homePath, useGoalHome, aboveShoppingList: Above }: ListPageProps) {
  const { t } = useTranslation();
  const { load } = useLists();
  const list = useRouteList(load);
  const back = useListBack(list, homePath);
  const goalHome = useGoalHome(list?.goalId ?? undefined);
  const navigate = useNavigate();
  const menu = useListMenu(list, async () => {
    await navigate(back.to, { replace: true, flushSync: true });
  });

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
      actions={<NavMenu label={t('ui.more')} items={menu.items} />}
    >
      {menu.question}
      <Sections>
        {Above !== undefined && list.kind === 'SHOPPING' && (
          <Above key={list.id} listId={list.id} />
        )}
        <ItemsSection list={list} />
      </Sections>
    </Page>
  );
}
