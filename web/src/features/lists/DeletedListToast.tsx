import { useTranslation } from 'react-i18next';
import { Toast } from '@/shared/ui';
import { useDeletedList } from './useLists';

/**
 * «Список „…“ удалён» with «Отменить» for 7 seconds after a List is deleted, on whatever screen the
 * Member is (spec #285); ⓧ finishes the delete at once. Placed once by the app, while a Member is
 * logged in: taken away, it drops the delete and the List stays.
 */
export function DeletedListToast() {
  const { t } = useTranslation();
  const { deleted, undo, finish } = useDeletedList();
  return (
    <Toast
      // Another List's is another message, announced again.
      key={deleted?.id}
      tone="info"
      message={deleted === undefined ? undefined : t('lists.deleted', { name: deleted.name })}
      action={{ label: t('ui.cancel'), onClick: undo }}
      onClose={finish}
    />
  );
}
