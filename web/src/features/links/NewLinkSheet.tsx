import { useState, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { fieldMessageKey, type FieldMessages } from '@/shared/api';
import {
  GroupedSection,
  InputRow,
  ListRow,
  Sections,
  SelectRow,
  Sheet,
  TextAreaRow,
  useFooterLines,
} from '@/shared/ui';
import { useNewFolderSheet } from './NewFolderSheet';
import { folderOf } from './useFolders';
import { detailProblems, newLinkId, type LinkDetails, type Links } from './useLinks';

/**
 * «Новая ссылка» opened from a screen: `open` opens it with a new Link's id, made once per opening
 * (S3); `sheet` is the open sheet, to render, or nothing. `folderId`: the Folder on show, offered
 * instead of the one used last.
 */
export function useNewLinkSheet(
  links: Links,
  folderId?: string,
): { open: () => void; sheet: ReactNode } {
  const [id, setId] = useState<string>();
  const sheet = id !== undefined && (
    <NewLinkSheet
      key={id}
      id={id}
      links={links}
      folderId={folderId}
      onClose={() => {
        setId(undefined);
      }}
    />
  );
  return {
    open: () => {
      setId(newLinkId());
    },
    sheet,
  };
}

interface NewLinkSheetProps {
  id: string;
  links: Links;
  folderId?: string;
  /** Closes the sheet: after «Отмена», Esc, or once saved. */
  onClose: () => void;
}

/**
 * «Новая ссылка»: «Адрес», the only thing it needs, «Название» and «Заметка», and the «Папка» it
 * goes into: the Folder on show, else the one used last (`Links.offered`), which leads the choice.
 * With no Folder at all the row «Новая папка» makes one, and the Link goes into it. Saved with
 * «Готово», offline too.
 */
function NewLinkSheet({ id, links, folderId, onClose }: NewLinkSheetProps) {
  const { t } = useTranslation();
  const lines = useFooterLines();
  const [details, setDetails] = useState<LinkDetails>({ address: '', title: '', note: '' });
  const [chosen, setChosen] = useState(folderId);
  const [fieldErrors, setFieldErrors] = useState<FieldMessages<keyof LinkDetails>>({});
  const [folderMissing, setFolderMissing] = useState(false);
  const newFolder = useNewFolderSheet((made) => {
    setChosen(made);
    setFolderMissing(false);
  });
  const { load } = links.folders;
  const folders = load.status === 'ready' ? load.value : [];
  // A Folder chosen here may be gone meanwhile: the offered one takes its place.
  const folder = folderOf(load, chosen) ?? links.offered;
  const offered = links.offered;

  function field(name: keyof LinkDetails) {
    return {
      name,
      value: details[name],
      onChange: (value: string) => {
        setDetails((before) => ({ ...before, [name]: value }));
      },
    };
  }

  async function done() {
    const problems = detailProblems(details);
    setFieldErrors({
      ...(problems.address !== undefined && { address: fieldMessageKey(problems.address) }),
      ...(problems.title !== undefined && { title: fieldMessageKey(problems.title) }),
      ...(problems.note !== undefined && { note: fieldMessageKey(problems.note) }),
    });
    setFolderMissing(load.status === 'ready' && folder === undefined);
    if (Object.keys(problems).length > 0 || folder === undefined) return;
    await links.add(id, folder.id, details);
    onClose();
  }

  return (
    <Sheet
      open
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
      title={t('links.newTitle')}
      onDone={() => void done()}
    >
      <Sections>
        <GroupedSection
          messages={lines.form({
            fields: ['address', 'title', 'note'],
            fieldErrors,
            hints: { note: t('links.optional') },
          })}
        >
          <InputRow
            label={t('links.address')}
            type="url"
            autoComplete="off"
            placeholder={t('links.addressExample')}
            {...field('address')}
          />
          <InputRow label={t('links.name')} autoComplete="off" {...field('title')} />
          <TextAreaRow label={t('links.note')} {...field('note')} />
        </GroupedSection>
        <GroupedSection
          label={t('links.folder.label')}
          messages={[folderMissing && { text: t('links.folder.needed'), tone: 'error' }]}
        >
          {folder !== undefined ? (
            <SelectRow
              label={t('links.folder.label')}
              name="folder"
              options={[
                ...folders.filter(({ id }) => id === offered?.id),
                ...folders.filter(({ id }) => id !== offered?.id),
              ].map(({ id: value, name: label }) => ({ value, label }))}
              value={folder.id}
              onChange={setChosen}
            />
          ) : (
            load.status === 'ready' && (
              <ListRow accent title={t('links.folder.newTitle')} onClick={newFolder.open} />
            )
          )}
        </GroupedSection>
      </Sections>
      {newFolder.sheet}
    </Sheet>
  );
}
