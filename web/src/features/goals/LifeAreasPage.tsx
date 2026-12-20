import { useCallback, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Navigate } from 'react-router';
import {
  EditableRow,
  GroupedSection,
  ListRow,
  LoadingRow,
  Page,
  Sections,
  SortableList,
  useAutoSaveText,
  useEditableList,
  useFooterLines,
  useReportFailure,
  useRowFailures,
  type ReportFailure,
  type SortableRow,
} from '@/shared/ui';
import { GOALS_PATH } from './goalsPaths';
import { NewLifeAreaSheet } from './NewLifeAreaSheet';
import { useAreaRatings } from './useAreaRatings';
import { useGoals } from './useGoals';
import { useHabits } from './useHabits';
import { newLifeAreaId, useLifeAreas, type LifeArea } from './useLifeAreas';
import { useGoalsSwitch } from './useGoalsSwitch';

interface LifeAreasPageProps {
  /** Path of Home, where the screen goes while the Goals switch is off. */
  homePath: string;
}

/**
 * The Life area editor «Сферы» (`/goals/areas`, from «⋯» on the hub), back to the hub: the
 * Member's Life areas in their order, each renamed in place with its Anchor («Подсказка») under
 * the name, both auto-saved. «Изменить» deletes (⊖, after «Удалить «Деньги»?») and reorders
 * (drag handle); a swipe or right-click deletes too. «+ Добавить» opens «Новая сфера». No limit on
 * their number. Not reachable while the Goals switch is off: it goes to Home.
 */
export function LifeAreasPage({ homePath }: LifeAreasPageProps) {
  const { t } = useTranslation();
  const { enabled } = useGoalsSwitch();
  if (enabled === false) return <Navigate to={homePath} replace />;
  return (
    <Page title={t('goals.areas.title')} back={{ to: GOALS_PATH, title: t('goals.title') }}>
      <Sections>
        <LifeAreasSection />
      </Sections>
    </Page>
  );
}

function LifeAreasSection() {
  const { t } = useTranslation();
  const lines = useFooterLines();
  const { load, add, rename, anchorTo, move, remove } = useLifeAreas();
  const ratings = useAreaRatings().load;
  const goals = useGoals().load;
  const habits = useHabits().load;
  const list = useEditableList();
  const failures = useRowFailures();
  // The id of the Life area being added, made once when the sheet opens (S3).
  const [addingId, setAddingId] = useState<string>();

  const areas = load.status === 'ready' ? load.value : [];

  return (
    <>
      {addingId !== undefined && (
        <NewLifeAreaSheet
          key={addingId}
          id={addingId}
          add={add}
          onClose={() => {
            setAddingId(undefined);
          }}
        />
      )}
      <GroupedSection
        header={t('goals.areas.title')}
        {...(areas.length > 0 && { edit: list.edit })}
        messages={[
          ...failures.messages,
          lines.failure(list.error),
          load.status === 'ready' && areas.length === 0 && { text: t('goals.areas.empty') },
        ]}
        after={
          load.status === 'loading' ? (
            <LoadingRow />
          ) : (
            <ListRow
              accent
              title={t('goals.areas.add')}
              onClick={() => {
                setAddingId(newLifeAreaId());
              }}
            />
          )
        }
      >
        {areas.length > 0 && (
          <SortableList
            items={areas}
            itemId={(area) => area.id}
            itemTitle={(area) => area.name}
            onMove={(area, to) => list.attempt(() => move(area, to))}
          >
            {(area, sortable) => (
              <LifeAreaRow
                area={area}
                sortable={sortable}
                rename={rename}
                anchorTo={anchorTo}
                onFailure={failures.report}
                busy={list.deleting === area.id}
                ratingCount={
                  ratings.status === 'ready'
                    ? ratings.value.filter((rating) => rating.lifeAreaId === area.id).length
                    : 0
                }
                goalCount={
                  goals.status === 'ready'
                    ? goals.value.filter((goal) => goal.lifeAreaId === area.id).length
                    : 0
                }
                habitCount={
                  habits.status === 'ready'
                    ? habits.value.filter((habit) => habit.lifeAreaId === area.id).length
                    : 0
                }
                onDelete={() => {
                  void list.remove(area.id, areas.length === 1, () => remove(area));
                }}
              />
            )}
          </SortableList>
        )}
      </GroupedSection>
    </>
  );
}

interface LifeAreaRowProps {
  area: LifeArea;
  sortable: SortableRow;
  rename: (area: LifeArea, name: string) => Promise<LifeArea>;
  anchorTo: (area: LifeArea, anchor: string) => Promise<LifeArea>;
  /** Tells the section about this row's failed save (or that it cleared), for its footer. */
  onFailure: ReportFailure;
  busy: boolean;
  /** How many Area ratings it has, which go with it. */
  ratingCount: number;
  /** How many Goals it has, of every year, which go to «Без сферы». */
  goalCount: number;
  /** How many Habits it has, stopped ones too, which go to «Без сферы». */
  habitCount: number;
  onDelete: () => void;
}

function LifeAreaRow({
  area,
  sortable,
  rename,
  anchorTo,
  onFailure,
  busy,
  ratingCount,
  goalCount,
  habitCount,
  onDelete,
}: LifeAreaRowProps) {
  const { t } = useTranslation();
  const anchorField = `${area.id}-anchor`;
  const saveName = useCallback(
    async (name: string) => (await rename(area, name)).name,
    [area, rename],
  );
  const saveAnchor = useCallback(
    async (anchor: string) => (await anchorTo(area, anchor)).anchor ?? '',
    [area, anchorTo],
  );
  const name = useAutoSaveText({ name: area.id, saved: area.name, save: saveName, required: true });
  const anchor = useAutoSaveText({ name: anchorField, saved: area.anchor ?? '', save: saveAnchor });

  // «14 оценок будут удалены, 2 цели и 1 привычка перейдут в «Без сферы».», leaving out a part
  // that is zero.
  const moved =
    goalCount > 0 && habitCount > 0
      ? t('goals.areas.deleteGoalsAndHabits', {
          goals: t('goals.areas.goalCount', { count: goalCount }),
          habits: t('goals.areas.habitCount', { count: habitCount }),
        })
      : goalCount > 0
        ? t('goals.areas.deleteGoals', { count: goalCount })
        : habitCount > 0 && t('goals.areas.deleteHabits', { count: habitCount });
  const parts = [
    ratingCount > 0 && t('goals.areas.deleteRatings', { count: ratingCount }),
    moved,
  ].filter((part) => part !== false);
  const text =
    parts.length === 2
      ? t('goals.areas.deleteParts', { first: parts[0], second: parts[1] })
      : parts[0];
  const message = text === undefined ? undefined : t('goals.areas.deleteMessage', { text });

  useReportFailure(onFailure, area.id, name.failure);
  useReportFailure(onFailure, anchorField, anchor.failure);

  return (
    <EditableRow
      title={area.name}
      busy={busy}
      sortable={sortable}
      input={{ ...name.input, label: t('goals.areas.nameOf', { name: area.name }) }}
      secondary={{
        ...anchor.input,
        label: t('goals.areas.anchorOf', { name: area.name }),
        placeholder: t('goals.areas.anchorPlaceholder'),
      }}
      confirm={{
        title: t('goals.areas.confirmDelete', { name: area.name }),
        ...(message !== undefined && { message }),
      }}
      onDelete={onDelete}
    />
  );
}
