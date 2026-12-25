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
  openedFromBack,
  Page,
  Sections,
  SelectRow,
  TextAreaRow,
  useAutoSaveChoice,
  useAutoSaveText,
} from '@/shared/ui';
import { KeptPageSection } from './KeptPageSection';
import { sourceName } from './linkAddress';
import { LinkPicture } from './LinkPicture';
import { VideoFields, VideoSection } from './LinkVideo';
import { useAskForVideo } from './useDownloads';
import { VideoDownload } from './VideoDownload';
import { LinkMenu } from './LinkMenu';
import { LinksMissing } from './LinksMissing';
import { folderPath } from './linksPaths';
import { hasKeptPage, useAskForPage, useKeptPage, type KeptPage } from './useKeptPage';
import {
  foldersFor,
  shownText,
  shownTitle,
  useLinks,
  type EditedTexts,
  type Link,
  type Links,
} from './useLinks';
import { useLeaveGonePicture } from './useOpenPicture';

/**
 * A Link's own screen (`/links/:linkId`), titled with its title or its page's, back to its Folder (to the search
 * when opened from there): its kept video, to play, or what the server says of getting it
 * (`VideoDownload`); its Kept page, or how far that is (`KeptPageSection`); in «⋯» getting either,
 * and deleting the Kept page (`LinkMenu`); «Открыть», which opens the source in a new tab,
 * naming it; «Название», «Описание» and «Заметка», each saved on its own; «Папка», which moves it; who
 * added it; what is kept of its video; «Удалить ссылку», after asking. A video from the phone
 * has no address: «Источник» says so instead of «Открыть». A Link that goes while open says so. Data
 * only through `useLinks()`.
 */
export function LinkPage() {
  const { t } = useTranslation();
  const { linkId } = useParams();
  const links = useLinks();
  const page = useKeptPage(linkId ?? '');
  const { load } = links;
  const link = load.status === 'ready' ? load.value.find(({ id }) => id === linkId) : undefined;
  useLeaveGonePicture(link, load.status === 'ready', page);
  if (link === undefined) {
    return <LinksMissing loading={load.status === 'loading'} text={t('links.notFound')} />;
  }
  return <OpenLink key={link.id} link={link} links={links} page={page} />;
}

function OpenLink({
  link,
  links,
  page,
}: {
  link: Link;
  links: Links;
  /** As `useKeptPage` gives it. */
  page: KeptPage | null | undefined;
}) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const from = openedFromBack(useLocation().state);
  const askingForVideo = useAskForVideo(link, links.askForVideo);
  const askingForPage = useAskForPage(link, links.askForPage);

  const back = from ?? { to: folderPath(link.folderId), title: link.folder.name };
  const picture = <LinkPicture link={link} />;
  return (
    <Page
      title={shownTitle(link, t) ?? t('links.link')}
      back={back}
      actions={
        <LinkMenu
          link={link}
          links={links}
          page={page}
          askingForVideo={askingForVideo}
          askingForPage={askingForPage}
        />
      }
    >
      <Sections>
        {typeof link.videoId === 'string' && (
          <VideoSection key={link.videoId} link={link} videoId={link.videoId} />
        )}
        <VideoDownload link={link} asking={askingForVideo} />
        <KeptPageSection link={link} page={page} asking={askingForPage} />
        <GroupedSection>
          {link.address === null ? (
            <ListRow title={t('links.source')} value={t('links.fromPhone')} leading={picture} />
          ) : (
            <ListRow
              href={link.address}
              title={t('links.open')}
              subtitle={sourceName(link.address, t)}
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
 * «Название», «Описание» (not for a video from a phone, and with a Kept page only the Members' own) and «Заметка», each saved on its own. The
 * first two hold the text shown: the Members' own, else the source's, which clearing brings back.
 * The address never changes.
 */
function LinkFields({ link, change }: { link: Link; change: Links['change'] }) {
  const { t } = useTranslation();
  const title = useDetail(link, 'title', change);
  const description = useDetail(link, 'description', change);
  const note = useDetail(link, 'note', change);
  const fromPhone = link.address === null;
  const own = typeof link.description === 'string';
  const typing = description.input.value !== (shownText(link, 'description') ?? '');
  // The Kept page says all of the page's; one that comes while a Member writes leaves what they wrote.
  const described = !fromPhone && (own || typing || !hasKeptPage(link));
  return (
    <GroupedSection messages={autoSaveMessages([title.failure, description.failure, note.failure])}>
      <InputRow
        label={t('links.name')}
        autoComplete="off"
        placeholder={fromPhone ? t('links.video.label') : undefined}
        {...title.input}
      />
      {described && (
        <TextAreaRow label={t('links.description')} labelShown {...description.input} />
      )}
      <TextAreaRow label={t('links.note')} labelShown {...note.input} />
    </GroupedSection>
  );
}

function useDetail(link: Link, field: keyof EditedTexts, change: Links['change']) {
  return useAutoSaveText({
    name: field,
    saved: shownText(link, field) ?? '',
    save: useCallback((value: string) => change(link, field, value), [link, field, change]),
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
