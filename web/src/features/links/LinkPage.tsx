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
import { linkSource } from './linkAddress';
import { LinkPicture } from './LinkPicture';
import { LinksMissing } from './LinksMissing';
import { folderPath } from './linksPaths';
import {
  foldersFor,
  shownTitle,
  useLinks,
  type Link,
  type LinkDetails,
  type Links,
} from './useLinks';

/**
 * A Link's own screen (`/links/:linkId`), titled with its title or its page's, back to its Folder (to the search
 * when opened from there): «Открыть», which opens the source in a new tab, naming it; «Название»,
 * «Заметка» and «Адрес», each saved on its own; «Папка», which moves it; who added it; «Удалить
 * ссылку», after asking. A Link that goes while open says so. Data only through `useLinks()`.
 */
export function LinkPage() {
  const { t } = useTranslation();
  const { linkId } = useParams();
  const links = useLinks();
  const navigate = useNavigate();
  const from = openedFromBack(useLocation().state);
  const { load } = links;
  const link = load.status === 'ready' ? load.value.find(({ id }) => id === linkId) : undefined;
  if (link === undefined) {
    return <LinksMissing loading={load.status === 'loading'} text={t('links.notFound')} />;
  }

  const back = from ?? { to: folderPath(link.folderId), title: link.folder.name };
  const source = linkSource(link.address);
  return (
    <Page title={shownTitle(link) ?? t('links.link')} back={back}>
      <Sections>
        <GroupedSection>
          <ListRow
            href={link.address}
            title={t('links.open')}
            subtitle={source.name}
            leading={<LinkPicture link={link} />}
          />
        </GroupedSection>
        <LinkFields key={link.id} link={link} change={links.change} />
        <FolderSection key={`folder-${link.id}`} link={link} links={links} />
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

/** «Название», «Заметка» and «Адрес», each saved on its own. */
function LinkFields({ link, change }: { link: Link; change: Links['change'] }) {
  const { t } = useTranslation();
  const title = useDetail(link, 'title', change);
  const note = useDetail(link, 'note', change);
  const address = useDetail(link, 'address', change);
  return (
    <GroupedSection messages={autoSaveMessages([title.failure, note.failure, address.failure])}>
      <InputRow
        label={t('links.name')}
        autoComplete="off"
        placeholder={link.pageTitle ?? undefined}
        {...title.input}
      />
      <TextAreaRow label={t('links.note')} {...note.input} />
      <InputRow label={t('links.address')} type="url" autoComplete="off" {...address.input} />
    </GroupedSection>
  );
}

function useDetail(link: Link, field: keyof LinkDetails, change: Links['change']) {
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
