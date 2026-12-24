import { useState, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { ActionSheet, type NavMenuItem } from '@/shared/ui';
import { listSettingsPath } from './listPaths';
import type { List } from './listTypes';
import { useGoalLists } from './useGoalLists';
import { deleteList } from './useLists';
import { useOwnsList } from './useOwnsList';
import { usePinMenuItem } from './usePins';

interface ListMenu {
  /** The entries the Member may use, in order. */
  items: readonly NavMenuItem[];
  /** The question «Удалить» asks: place it on the screen, outside the menu. */
  question: ReactNode;
}

/**
 * The List menu (spec #285): the one source of a List's entries, their order and who sees them:
 * «Настройки», «Закрепить на главной» / «Открепить от главной» (left out until the Pins are read)
 * and, for the Owner, «Удалить». A Goal list has only the Pin entry: it has no settings, and it is
 * deleted with its Goal (the server would let the Owner delete it alone). None without a List.
 *
 * «Удалить» asks first, then waits for `leave` (a screen of the List goes elsewhere, with
 * `flushSync`) and deletes the List (`deleteList`: it can be undone for 7 seconds), offline too.
 */
export function useListMenu(list: List | undefined, leave?: () => Promise<void>): ListMenu {
  const { t } = useTranslation();
  const [asking, setAsking] = useState(false);
  const pinItem = usePinMenuItem(list?.id);
  const owned = useOwnsList(list);
  if (list === undefined) return { items: [], question: null };

  const pinItems = pinItem === undefined ? [] : [pinItem];
  if (list.goalId != null) return { items: pinItems, question: null };
  return {
    items: [
      { label: t('lists.settingsLink'), to: listSettingsPath(list.id) },
      ...pinItems,
      ...(owned
        ? [
            {
              label: t('ui.delete'),
              destructive: true,
              onSelect: () => {
                setAsking(true);
              },
            },
          ]
        : []),
    ],
    question: (
      <ActionSheet
        open={asking}
        onOpenChange={setAsking}
        title={t(
          list.visibility === 'SHARED' ? 'lists.confirmDeleteShared' : 'lists.confirmDelete',
          { name: list.name },
        )}
        actions={[
          {
            label: t('ui.delete'),
            destructive: true,
            onSelect: () => {
              // Leave first: a screen still open would say for a moment that there is no such List.
              void (leave?.() ?? Promise.resolve()).then(() => {
                deleteList(list);
              });
            },
          },
        ]}
      />
    ),
  };
}

/**
 * The List menu's entries for a Goal's Goal list, on its Goal page (which stands for the List
 * screen); none for a Goal without one.
 */
export function useGoalListMenuItems(goalId: string | undefined): readonly NavMenuItem[] {
  return useListMenu(useGoalLists()?.get(goalId ?? '')).items;
}
