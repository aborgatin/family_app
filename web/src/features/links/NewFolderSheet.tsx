import { useState, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import type { Visibility } from '@/features/lists';
import { fieldMessageKey } from '@/shared/api';
import {
  GroupedSection,
  IconChoice,
  IconSquareButton,
  InputRow,
  SegmentedControl,
  Sheet,
  useFooterLines,
  type IconPicture,
  type IconValue,
} from '@/shared/ui';
import { DEFAULT_FOLDER_ICON, FOLDER_VISIBILITIES } from './folderIcon';
import { newFolderId, useFolders } from './useFolders';

/**
 * «Новая папка» opened from a screen or from «Новая ссылка»: `open` opens it with a new Folder's
 * id, made once per opening (S3); `sheet` is the open sheet, to render, or nothing. `onSaved` gets
 * the id of the Folder it made.
 */
export function useNewFolderSheet(onSaved?: (id: string) => void): {
  open: () => void;
  sheet: ReactNode;
} {
  const [id, setId] = useState<string>();
  const sheet = id !== undefined && (
    <NewFolderSheet
      key={id}
      id={id}
      onSaved={onSaved}
      onClose={() => {
        setId(undefined);
      }}
    />
  );
  return {
    open: () => {
      setId(newFolderId());
    },
    sheet,
  };
}

interface NewFolderSheetProps {
  id: string;
  onSaved?: (id: string) => void;
  /** Closes the sheet: after «Отмена», Esc, or once saved. */
  onClose: () => void;
}

/**
 * «Новая папка»: Название with the icon next to it (the default until a picture or a colour is
 * picked; only what was picked is sent) and Visibility, «Общая» unless changed. Saved with
 * «Готово», offline too.
 */
function NewFolderSheet({ id, onSaved, onClose }: NewFolderSheetProps) {
  const { t } = useTranslation();
  const lines = useFooterLines();
  const { create } = useFolders();
  const [name, setName] = useState('');
  const [nameMissing, setNameMissing] = useState(false);
  const [visibility, setVisibility] = useState<Visibility>('SHARED');
  /** The picture and colour the Member picked, each `undefined` until picked. */
  const [picked, setPicked] = useState<Partial<IconValue<IconPicture>>>({});
  const [choosingIcon, setChoosingIcon] = useState(false);
  const icon = { ...DEFAULT_FOLDER_ICON, ...picked };

  async function done() {
    setNameMissing(name.trim() === '');
    if (name.trim() === '') return;
    await create(id, {
      name: name.trim(),
      visibility,
      ...(picked.icon !== undefined && { icon: picked.icon }),
      ...(picked.color !== undefined && { iconColor: picked.color }),
    });
    onSaved?.(id);
    onClose();
  }

  return (
    <Sheet
      open
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
      title={t('links.folder.newTitle')}
      onDone={() => void done()}
      focusFirstField={false}
    >
      <GroupedSection
        messages={lines.form({
          fields: ['name'],
          fieldErrors: nameMissing ? { name: fieldMessageKey('required') } : {},
        })}
      >
        <InputRow
          label={t('links.folder.name')}
          name="name"
          autoComplete="off"
          value={name}
          onChange={setName}
          trailing={
            <IconSquareButton
              {...icon}
              label={t('links.folder.icon')}
              onClick={() => {
                setChoosingIcon(true);
              }}
            />
          }
        />
        <SegmentedControl
          label={t('links.folder.visibility.label')}
          labelHidden
          name="visibility"
          options={FOLDER_VISIBILITIES.map(({ value, label }) => ({ value, label: t(label) }))}
          value={visibility}
          onChange={setVisibility}
        />
      </GroupedSection>
      <IconChoice
        open={choosingIcon}
        onOpenChange={setChoosingIcon}
        value={icon}
        onChange={(pick) => {
          setPicked((before) => ({ ...before, ...pick }));
        }}
      />
    </Sheet>
  );
}
