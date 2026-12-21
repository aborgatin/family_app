import { useCallback, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Navigate, useNavigate } from 'react-router';
import { useSession } from '@/features/auth';
import {
  autoSaveMessages,
  ConfirmRow,
  GroupedSection,
  IconChoice,
  IconSquare,
  InputRow,
  ListRow,
  Page,
  SegmentedControl,
  Sections,
  SwitchRow,
  useAutoSaveChoice,
  useAutoSaveText,
} from '@/shared/ui';
import { listIcon } from './listIcon';
import { useListIconPictures } from './listIconSets';
import { ListMissing, useRouteList } from './ListMissing';
import { listCategoriesPath, listPath } from './listPaths';
import {
  hasVisibility,
  KIND_TEXTS,
  type List,
  type ListDetails,
  type Visibility,
  VISIBILITY_CHOICES,
} from './listTypes';
import type { GoalHome } from './useGoalLists';
import { useListBack } from './useListBack';
import { useLists } from './useLists';
import { useMute } from './useMute';

interface ListSettingsPageProps {
  /** Path of Home, where the screen goes after deleting the List, or when the List is gone. */
  homePath: string;
  /** A Goal list's Goal page, which stands for its settings too. */
  useGoalHome: GoalHome;
}

/**
 * «Настройки списка» (`/lists/:id/settings`), back to the List: «Название» for either Member,
 * «Иконка» for either Member (the List icon, chosen in IconChoice, each pick saved at once),
 * Visibility («Личный» / «Общий») only for the Owner and never for a Wish list or a Child list
 * (the server enforces all three), «Без уведомлений» on a Shared list (Child lists included; Mute,
 * the Member's own, through `useMute`), a Shopping list's «Категории» with «Переносить купленное
 * вниз» (Keep bought in place), and «Удалить список», only for the Owner (the server enforces
 * it), which asks first and then goes where the List's back goes: Home, «Списки» or the Child
 * page (`useListBack`). A List that disappears while open says so. A Goal list has no settings
 * (always Private, deleted with its Goal; the server refuses a Visibility change), so the screen,
 * reachable only by its address, goes to its Goal page. Data only through `useLists()`.
 */
export function ListSettingsPage({ homePath, useGoalHome }: ListSettingsPageProps) {
  const { t } = useTranslation();
  const { session } = useSession();
  const { load, save, remove } = useLists();
  const list = useRouteList(load);
  const goalHome = useGoalHome(list?.goalId ?? undefined);

  if (list === undefined) {
    return <ListMissing load={load} homePath={homePath} />;
  }
  if (goalHome !== undefined) {
    return <Navigate to={goalHome.to} replace />;
  }
  // Until the pull after creating it, a List has no Owner yet: only its creator has it.
  const owned = list.ownerId === undefined || list.ownerId === session.member?.id;
  return (
    <Page title={t('lists.settings')} back={{ to: listPath(list.id), title: list.name }}>
      <Sections>
        <ListDetailsSection key={list.id} list={list} owned={owned} save={save} />
        {list.visibility === 'SHARED' && <MuteSection key={`mute-${list.id}`} list={list} />}
        {list.kind === 'SHOPPING' && (
          <CategoriesSection key={`categories-${list.id}`} list={list} save={save} />
        )}
        {owned && <DeleteListSection list={list} remove={remove} homePath={homePath} />}
      </Sections>
    </Page>
  );
}

interface ListDetailsSectionProps {
  list: List;
  /** Whether the Member is the List's Owner, who alone may change its Visibility or delete it. */
  owned: boolean;
  save: (id: string, fields: Partial<ListDetails>) => Promise<void>;
}

/**
 * «Название», auto-saved, and the Owner's Visibility segments (none for a Wish list or a Child
 * list: both are always Shared).
 */
function ListDetailsSection({ list, owned, save }: ListDetailsSectionProps) {
  const { t } = useTranslation();
  const { id } = list;

  const name = useAutoSaveText({
    name: 'name',
    saved: list.name,
    save: useCallback(
      async (value: string) => {
        await save(id, { name: value.trim() });
        return value.trim();
      },
      [id, save],
    ),
    required: true,
  });
  const visibility = useAutoSaveChoice<Visibility>({
    name: 'visibility',
    saved: list.visibility,
    save: useCallback(
      async (value: Visibility) => {
        await save(id, { visibility: value });
        return value;
      },
      [id, save],
    ),
  });

  const visibilities = VISIBILITY_CHOICES.map(({ value, label }) => ({ value, label: t(label) }));

  return (
    <GroupedSection messages={autoSaveMessages([name.failure, visibility.failure])}>
      <InputRow label={t('lists.name')} autoComplete="off" {...name.input} />
      <IconRow list={list} save={save} />
      {owned && hasVisibility(list.kind) && list.childId == null && (
        <SegmentedControl
          label={t('lists.visibility.label')}
          options={visibilities}
          {...visibility.control}
        />
      )}
    </GroupedSection>
  );
}

/**
 * «Иконка»: the List icon as it shows now, opening IconChoice, whose every pick is a List upsert
 * at once (offline too, through the Outbox), whoever owns the List, of only the field picked: a
 * picture or colour never chosen stays `null`, the kind's.
 */
function IconRow({ list, save }: Pick<ListDetailsSectionProps, 'list' | 'save'>) {
  const { t } = useTranslation();
  const pictures = useListIconPictures();
  const [choosing, setChoosing] = useState(false);
  const icon = listIcon(list);
  return (
    <>
      <ListRow
        title={t('lists.icon.row')}
        value={<IconSquare {...icon} />}
        onClick={() => {
          setChoosing(true);
        }}
      />
      <IconChoice
        open={choosing}
        onOpenChange={setChoosing}
        pictures={pictures}
        value={icon}
        onChange={(pick) => {
          void save(
            list.id,
            pick.icon === undefined ? { iconColor: pick.color } : { icon: pick.icon },
          );
        }}
      />
    </>
  );
}

/** The switch row's `name`, which its footer refers to. */
const MUTE_ROW = 'muted';

/**
 * «Без уведомлений»: the Member's Mute of a Shared list, saved at once on this device and sent
 * through the Outbox (offline too). The footer says what it stops, naming the kind's Items.
 */
function MuteSection({ list }: { list: List }) {
  const { t } = useTranslation();
  const mute = useMute(list.id);
  // Until the first local read: shown off, a Muted List would flip on, and a tap would be lost.
  if (mute === undefined) return null;
  const { muted, setMuted } = mute;
  return (
    <GroupedSection messages={[{ text: t(KIND_TEXTS[list.kind].muteAbout), row: MUTE_ROW }]}>
      <SwitchRow
        label={t('lists.mute.switch')}
        name={MUTE_ROW}
        value={muted}
        onChange={(value) => void setMuted(value)}
      />
    </GroupedSection>
  );
}

/** The switch row's `name`. */
const KEEP_BOUGHT_ROW = 'keepBoughtInPlace';

/**
 * A Shopping list's «Категории» group: the row to the Categories screen and, under it,
 * «Переносить купленное вниз», the negation of the List's Keep bought in place, auto-saved
 * through the List upsert (offline too, through the Outbox). The footer says when to turn it off.
 */
function CategoriesSection({
  list,
  save,
}: {
  list: List;
  save: (id: string, fields: Partial<ListDetails>) => Promise<void>;
}) {
  const { t } = useTranslation();
  const { id } = list;
  // The switch «Переносить купленное вниз» is on when the List does not keep bought in place:
  // `saved` and `save` both negate `keepBoughtInPlace`.
  const keepBoughtSwitch = useAutoSaveChoice<boolean>({
    name: KEEP_BOUGHT_ROW,
    saved: list.keepBoughtInPlace !== true,
    save: useCallback(
      async (value: boolean) => {
        await save(id, { keepBoughtInPlace: !value });
        return value;
      },
      [id, save],
    ),
  });
  return (
    <GroupedSection
      messages={[
        ...autoSaveMessages([keepBoughtSwitch.failure]),
        { text: t('lists.keepBoughtInPlace.about') },
      ]}
    >
      <ListRow title={t('lists.categories')} to={listCategoriesPath(id)} />
      <SwitchRow label={t('lists.keepBoughtInPlace.switch')} {...keepBoughtSwitch.control} />
    </GroupedSection>
  );
}

interface DeleteListSectionProps {
  list: List;
  remove: (id: string) => Promise<void>;
  homePath: string;
}

/**
 * «Удалить список»: asks «Удалить „…“ со всем содержимым?», deletes, and goes where the List's
 * back goes (`useListBack`): Home or «Списки», the Child page for a Child list.
 */
function DeleteListSection({ list, remove, homePath }: DeleteListSectionProps) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const back = useListBack(list, homePath);
  return (
    <GroupedSection>
      <ConfirmRow
        title={t('lists.delete')}
        confirm={{
          title: t('lists.confirmDelete', { name: list.name }),
          action: t('ui.delete'),
        }}
        onConfirm={() => {
          // Leave first: the List is gone from the local store as soon as it is deleted.
          void navigate(back.to, { replace: true });
          void remove(list.id);
        }}
      />
    </GroupedSection>
  );
}
