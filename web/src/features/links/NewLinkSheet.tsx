import { useState, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { fieldMessageKey, type FieldMessages } from '@/shared/api';
import {
  FileRow,
  GroupedSection,
  InputRow,
  ListRow,
  ProgressRow,
  Sections,
  SelectRow,
  Sheet,
  TextAreaRow,
  useFooterLines,
} from '@/shared/ui';
import { useNewFolderSheet } from './NewFolderSheet';
import { folderOf } from './useFolders';
import { detailProblems, newLinkId, type LinkDetails, type Links } from './useLinks';
import { useVideoUpload } from './useVideoUpload';
import { VIDEO_TYPES } from './videosApi';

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
 * «Новая ссылка»: «Адрес», the only thing it needs, or «Видео с телефона» instead of one, uploaded
 * with «Готово» (which needs the internet; «Отмена» stops it); «Название» and «Заметка», and the «Папка» it
 * goes into: the Folder on show, else the one used last (`Links.offered`), which leads the choice.
 * It stays as it was when the sheet opened: a pull meanwhile doesn't switch it, and once it is gone
 * the Member chooses another themselves, so a private Link never goes into a Shared Folder unseen.
 * With no Folder at all the row «Новая папка» makes one, and the Link goes into it. Saved with
 * «Готово», an address offline too.
 */
function NewLinkSheet({ id, links, folderId, onClose }: NewLinkSheetProps) {
  const { t } = useTranslation();
  const lines = useFooterLines();
  const [details, setDetails] = useState<LinkDetails>({ address: '', title: '', note: '' });
  /** The Folder offered, once known: its id, or `null` without any Folder. */
  const [offeredId, setOfferedId] = useState<string | null | undefined>(folderId);
  if (offeredId === undefined && links.offered !== undefined) {
    setOfferedId(links.offered?.id ?? null);
  }
  const [video, setVideo] = useState<File>();
  const upload = useVideoUpload();
  const uploading = upload.part !== undefined;
  const [chosen, setChosen] = useState<string>();
  const [fieldErrors, setFieldErrors] = useState<FieldMessages<keyof LinkDetails>>({});
  const [folderMissing, setFolderMissing] = useState(false);

  function choose(id: string) {
    setChosen(id);
    setFolderMissing(false);
  }
  const newFolder = useNewFolderSheet(choose);
  const { load } = links.folders;
  const folders = load.status === 'ready' ? load.value : [];
  const folder = folderOf(load, chosen ?? offeredId ?? undefined);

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
    const { title, note } = details;
    const problems = detailProblems(video === undefined ? details : { title, note });
    setFieldErrors({
      ...(problems.address !== undefined && { address: fieldMessageKey(problems.address) }),
      ...(problems.title !== undefined && { title: fieldMessageKey(problems.title) }),
      ...(problems.note !== undefined && { note: fieldMessageKey(problems.note) }),
    });
    setFolderMissing(load.status === 'ready' && folder === undefined);
    if (Object.keys(problems).length > 0 || folder === undefined) return;
    if (video === undefined) {
      await links.add(id, folder.id, details);
    } else if (
      !(await upload.run((options) => links.addWithVideo(id, folder.id, details, video, options)))
    ) {
      return;
    }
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
      busy={uploading}
      focusFirstField={false}
    >
      <Sections>
        <GroupedSection
          messages={lines.form({
            fields: ['address', 'title', 'note'],
            fieldErrors,
            formError: upload.failure,
            hints: { note: t('links.optional') },
          })}
        >
          {video === undefined && (
            <InputRow
              label={t('links.address')}
              type="url"
              autoComplete="off"
              placeholder={t('links.addressExample')}
              {...field('address')}
            />
          )}
          {upload.part === undefined ? (
            <FileRow
              label={t('links.video.fromPhone')}
              name="video"
              accept={VIDEO_TYPES}
              value={video?.name ?? t('links.video.choose')}
              onChange={setVideo}
              atOnce
            />
          ) : (
            <ProgressRow label={t('links.video.uploading')} part={upload.part} />
          )}
          {video !== undefined && !uploading && (
            <ListRow
              title={t('links.video.without')}
              onClick={() => {
                setVideo(undefined);
              }}
            />
          )}
          <InputRow label={t('links.name')} autoComplete="off" {...field('title')} />
          <TextAreaRow label={t('links.note')} {...field('note')} />
        </GroupedSection>
        <GroupedSection
          label={t('links.folder.label')}
          messages={[
            folderMissing && {
              text: t(folders.length > 0 ? 'links.folder.choose' : 'links.folder.needed'),
              tone: 'error',
              row: 'folder',
              announce: true,
            },
          ]}
        >
          {folders.length > 0 && offeredId !== undefined ? (
            <SelectRow
              label={t('links.folder.label')}
              name="folder"
              options={[
                ...(folder === undefined ? [{ id: '', name: t('links.folder.choose') }] : []),
                ...folders.filter(({ id }) => id === offeredId),
                ...folders.filter(({ id }) => id !== offeredId),
              ].map(({ id: value, name: label }) => ({ value, label }))}
              value={folder?.id ?? ''}
              onChange={choose}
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
