import { useCallback } from 'react';
import { useTranslation } from 'react-i18next';
import { useLocation, useNavigate, useParams } from 'react-router';
import { useSession } from '@/features/auth';
import { memberByline, useFamilyMembers } from '@/features/members';
import {
  autoSaveMessages,
  ConfirmRow,
  GroupedSection,
  InputRow,
  ListRow,
  NavMenu,
  openedFromBack,
  Page,
  Sections,
  SelectRow,
  TextAreaRow,
  useAutoSaveChoice,
  useAutoSaveText,
} from '@/shared/ui';
import { linkSource } from './linkAddress';
import { LinkPicture } from './LinkPicture';
import { VideoFields, VideoSection } from './LinkVideo';
import { canAskForVideo, useAskForVideo } from './useDownloads';
import { VideoDownload } from './VideoDownload';
import { LinksMissing } from './LinksMissing';
import { folderPath } from './linksPaths';
import {
  foldersFor,
  shownDescription,
  shownTitle,
  useLinks,
  type Link,
  type LinkTexts,
  type Links,
} from './useLinks';

/**
 * A Link's own screen (`/links/:linkId`), titled with its title or its page's, back to its Folder (to the search
 * when opened from there): its kept video, to play, or what the server says of getting it
 * (`VideoDownload`; «Скачать» in «⋯» while it never tried); «Открыть», which opens the source in a new tab,
 * naming it; «Название» and «Заметка», each saved on its own, and between them «Описание», when there
 * is one, to read; «Папка», which moves it; who
 * added it; «Добавить видео» or what is kept; «Удалить ссылку», after asking. A video from the phone
 * has no address: «Источник» says so instead of «Открыть». A Link that goes while open says so. Data
 * only through `useLinks()`.
 */
export function LinkPage() {
  const { t } = useTranslation();
  const { linkId } = useParams();
  const links = useLinks();
  const { load } = links;
  const link = load.status === 'ready' ? load.value.find(({ id }) => id === linkId) : undefined;
  if (link === undefined) {
    return <LinksMissing loading={load.status === 'loading'} text={t('links.notFound')} />;
  }
  return <OpenLink key={link.id} link={link} links={links} />;
}

function OpenLink({ link, links }: { link: Link; links: Links }) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const from = openedFromBack(useLocation().state);
  const asking = useAskForVideo(link, links.askForVideo);

  const back = from ?? { to: folderPath(link.folderId), title: link.folder.name };
  const source = linkSource(link.address);
  const picture = <LinkPicture link={link} />;
  return (
    <Page
      title={shownTitle(link, t) ?? t('links.link')}
      back={back}
      actions={
        links.downloads &&
        canAskForVideo(link) && (
          <NavMenu
            label={t('ui.more')}
            items={[{ label: t('links.video.download'), onSelect: () => void asking.ask() }]}
          />
        )
      }
    >
      <Sections>
        {typeof link.videoId === 'string' && (
          <VideoSection key={link.videoId} link={link} videoId={link.videoId} />
        )}
        <VideoDownload link={link} asking={asking} />
        <GroupedSection>
          {link.address === null ? (
            <ListRow title={t('links.source')} value={t('links.fromPhone')} leading={picture} />
          ) : (
            <ListRow
              href={link.address}
              title={t('links.open')}
              subtitle={source.name}
              leading={picture}
            />
          )}
        </GroupedSection>
        <LinkFields link={link} change={links.change} />
        <FolderSection link={link} links={links} />
        <VideoFields link={link} links={links} />
        <GroupedSection>
          <ConfirmRow
            title={t('links.delete')}
            confirm={{ title: t('links.confirmDelete'), action: t('ui.delete') }}
            onConfirm={() => {
              // Leave first: the Link is gone from the local store as soon as it is deleted.
              void navigate(back.to, { replace: true });
              void links.remove(link.id);
            }}
          />
        </GroupedSection>
      </Sections>
    </Page>
  );
}

/**
 * «Название» and «Заметка», each saved on its own, and «Описание», only read; the address never
 * changes.
 */
function LinkFields({ link, change }: { link: Link; change: Links['change'] }) {
  const { t } = useTranslation();
  const title = useDetail(link, 'title', change);
  const note = useDetail(link, 'note', change);
  const description = shownDescription(link);
  return (
    <GroupedSection messages={autoSaveMessages([title.failure, note.failure])}>
      <InputRow
        label={t('links.name')}
        autoComplete="off"
        placeholder={link.pageTitle ?? (link.address === null ? t('links.video.label') : undefined)}
        {...title.input}
      />
      {description !== null && (
        <TextAreaRow
          label={t('links.description')}
          name="description"
          value={description}
          onChange={noChange}
          readOnly
        />
      )}
      <TextAreaRow label={t('links.note')} {...note.input} />
    </GroupedSection>
  );
}

/** For a text that is only read. */
const noChange = () => undefined;

function useDetail(link: Link, field: keyof LinkTexts, change: Links['change']) {
  const { id } = link;
  return useAutoSaveText({
    name: field,
    saved: link[field] ?? '',
    save: useCallback((value: string) => change(id, field, value), [id, field, change]),
  });
}

/** «Папка»: moves the Link, offering only the Folders it may go to; under it who added it. */
function FolderSection({ link, links }: { link: Link; links: Links }) {
  const { t } = useTranslation();
  const memberId = useSession().session.member?.id;
  const members = useFamilyMembers();
  const { move, folders } = links;
  const { id } = link;
  const folder = useAutoSaveChoice<string>({
    name: 'folder',
    saved: link.folderId,
    save: useCallback(
      async (folderId: string) => {
        await move(id, folderId);
        return folderId;
      },
      [id, move],
    ),
  });
  const targets =
    folders.load.status === 'ready' ? foldersFor(link, folders.load.value, memberId) : [];
  const addedBy = memberByline(members, link.creatorId, link.createdAt);
  return (
    <GroupedSection
      messages={[
        ...autoSaveMessages([folder.failure]),
        addedBy !== undefined && { text: t('links.addedBy', addedBy) },
      ]}
    >
      <SelectRow
        label={t('links.folder.label')}
        options={targets.map(({ id: value, name: label }) => ({ value, label }))}
        {...folder.control}
      />
    </GroupedSection>
  );
}
