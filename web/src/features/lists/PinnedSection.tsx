import { useTranslation } from 'react-i18next';
import { Button, GroupedSection, Link, LoadingRow } from '@/shared/ui';
import { ListLinkRow } from './ListLinkRow';
import { LISTS_PATH } from './listPaths';
import { LIST_KINDS, type List } from './listTypes';
import { useNewListSheet } from './NewListSheet';
import { type GoalHome, isGoalList } from './useGoalLists';
import { useOpenItemCounts } from './useItems';
import { OPENED_FROM_HOME } from './useListBack';
import { useLists } from './useLists';
import { usePinnedListIds } from './usePins';

interface PinnedSectionProps {
  /** The Member's Goals switch (`undefined` while it can't be told): off, Goal lists are hidden. */
  goalsEnabled: boolean | undefined;
  /** A Goal list's Goal page, which its row opens, named after the Goal. */
  useGoalHome: GoalHome;
}

/**
 * «Закреплённые» on Home (spec #13): the Lists the Member pinned (`usePinnedListIds`), ordered by
 * List kind (Покупки, TODO, Желания), then by name, each a `ListLinkRow` with its List icon, its
 * Visibility badge, name and count of open Items, opened from Home (`OPENED_FROM_HOME`). A Pin of
 * a List this device does not have (made Private by the other Member) is left out, and so is a
 * Goal list's while the Goals switch is off. With none, the hint how to pin one.
 * The header's two icons, always there: «Новый список» (the sheet with «Закрепить на главной» on)
 * and «Все списки», the screen «Списки».
 */
export function PinnedSection({ goalsEnabled, useGoalHome }: PinnedSectionProps) {
  const { t } = useTranslation();
  const { load, save } = useLists();
  const newList = useNewListSheet(save, { pinned: true });
  const pinned = usePinnedListIds();
  const openCounts = useOpenItemCounts();
  const loading = load.status === 'loading' || pinned === undefined;

  const lists =
    load.status === 'ready' && pinned !== undefined
      ? load.value
          .filter((list) => pinned.has(list.id))
          .filter((list) => !isGoalList(list) || goalsEnabled === true)
          // `useLists()` gives them by name: a stable sort keeps that within each kind.
          .sort((a, b) => LIST_KINDS.indexOf(a.kind) - LIST_KINDS.indexOf(b.kind))
      : [];

  return (
    <>
      {newList.sheet}
      <GroupedSection
        header={t('lists.pin.title')}
        controls={
          <>
            <Button
              size="small"
              icon="add"
              label={t('lists.newTitle')}
              onClick={() => {
                newList.open();
              }}
            />
            <Link size="small" icon="lists" label={t('lists.pin.all')} to={LISTS_PATH} />
          </>
        }
        messages={[!loading && lists.length === 0 && { text: t('lists.pin.empty') }]}
        after={loading ? <LoadingRow /> : undefined}
      >
        {lists.map((list) => (
          <PinnedRow key={list.id} list={list} openCounts={openCounts} useGoalHome={useGoalHome} />
        ))}
      </GroupedSection>
    </>
  );
}

/** A pinned List's row; a Goal list's opens its Goal page and is named after the Goal. */
function PinnedRow({
  list,
  openCounts,
  useGoalHome,
}: {
  list: List;
  openCounts: ReadonlyMap<string, number> | undefined;
  useGoalHome: GoalHome;
}) {
  const goalHome = useGoalHome(list.goalId ?? undefined);
  return (
    <ListLinkRow
      list={list}
      openCounts={openCounts}
      state={OPENED_FROM_HOME}
      showVisibility
      {...(goalHome !== undefined && { to: goalHome.to, title: goalHome.title })}
    />
  );
}
