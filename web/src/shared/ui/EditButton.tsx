import { useTranslation } from 'react-i18next';
import { Button } from './Button';

/** An edit-mode list's switch: `editing` and what turns it on and off (`useEditableList().edit`). */
export interface EditMode {
  editing: boolean;
  onEditingChange: (editing: boolean) => void;
}

interface EditButtonProps extends EditMode {
  /** `small` in a `GroupedSection`'s header; the default size in a `Page`'s nav bar. */
  size?: 'small';
}

/**
 * «Изменить» / «Готово»: turns an edit-mode list's edit mode on and off. In its `GroupedSection`'s
 * header, or in the nav bar (`Page` `actions`) of a screen that is that one list («Лекарства»,
 * «Поля профиля»), whose section then has `edit.inNavBar`.
 */
export function EditButton({ editing, onEditingChange, size }: EditButtonProps) {
  const { t } = useTranslation();
  return (
    <Button
      {...(size !== undefined && { size })}
      onClick={() => {
        onEditingChange(!editing);
      }}
    >
      {editing ? t('ui.done') : t('ui.edit')}
    </Button>
  );
}
