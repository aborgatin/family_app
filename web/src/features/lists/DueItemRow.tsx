import { useTranslation } from 'react-i18next';
import { DoneToggle, ListRow } from '@/shared/ui';
import { dueDateCaption } from './dueDates';
import { listItemPath } from './listPaths';
import { KIND_TEXTS, type Item } from './listTypes';
import type { DueItem } from './useDueItems';
import { OPENED_FROM_HOME } from './useListBack';

interface DueItemRowProps {
  due: DueItem;
  /** Ticks the item, or unticks it (`useDueItems`). */
  setDone: (item: Item, done: boolean) => void;
}

/**
 * A todo item's row on Home («Сегодня»): its Done toggle, its text, and under it the Due date (red
 * while it is overdue and open, as in its List) and the List's name (`DueItem`). A tap beside the toggle opens
 * the Item screen, whose List then goes back to Home.
 */
export function DueItemRow({ due: { item, list, listName }, setDone }: DueItemRowProps) {
  const { t } = useTranslation();
  // By the device's clock, read when the row renders, as in the List.
  const dueDate = dueDateCaption(t, item, new Date());
  return (
    <ListRow
      to={listItemPath(list.id, item.id)}
      state={OPENED_FROM_HOME}
      title={item.text}
      muted={item.done}
      toggle={
        <DoneToggle
          label={t(KIND_TEXTS[list.kind].doneToggle, { text: item.text })}
          done={item.done}
          onChange={(done) => {
            setDone(item, done);
          }}
        />
      }
      caption={[
        ...(dueDate === undefined ? [] : [dueDate]),
        { text: t('lists.due.inList', { name: listName }) },
      ]}
    />
  );
}
