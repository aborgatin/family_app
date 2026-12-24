import { useTranslation } from 'react-i18next';
import { formatFileSize } from '@/shared/numbers';
import {
  ConfirmRow,
  EditableRow,
  EditButton,
  EmptyState,
  GroupedSection,
  LoadingRow,
  Page,
  Sections,
  useEditableList,
} from '@/shared/ui';
import { removeAllFromDevice, removeFromDevice, useDeviceVideos } from './deviceVideos';
import { linkPath } from './linksPaths';
import { shownName, useLinks } from './useLinks';

/**
 * Settings «Видео на устройстве» (`/settings/videos`, spec #290): the Links whose video is saved on
 * this device, the largest first, each opening its Link; «Убрать» (a swipe, right-click or
 * «Изменить») takes one off at once, «Убрать все» asks. The Family's videos stay. All from the
 * device, so the same offline.
 */
export function DeviceVideosPage({ settingsPath }: { settingsPath: string }) {
  const { t } = useTranslation();
  const { load } = useLinks();
  const { copies } = useDeviceVideos();
  const list = useEditableList();

  const loading = load.status === 'loading' || copies === undefined;
  const videos = loading
    ? []
    : load.value
        .flatMap((link) => {
          const size = copies.get(link.videoId ?? '');
          return size === undefined || typeof link.videoId !== 'string'
            ? []
            : [{ linkId: link.id, videoId: link.videoId, name: shownName(link, t), size }];
        })
        .sort((a, b) => b.size - a.size || a.name.localeCompare(b.name, 'ru'));

  const title = t('links.video.device.title');
  return (
    <Page
      title={title}
      back={{ to: settingsPath, title: t('settings.title') }}
      {...(videos.length > 0 && { actions: <EditButton {...list.edit} /> })}
    >
      {!loading && videos.length === 0 ? (
        <EmptyState>{t('links.video.device.none')}</EmptyState>
      ) : (
        <Sections>
          <GroupedSection label={title} edit={{ ...list.edit, inNavBar: true }}>
            {loading ? (
              <LoadingRow />
            ) : (
              videos.map(({ linkId, videoId, name, size }) => (
                <EditableRow
                  key={videoId}
                  title={name}
                  value={formatFileSize(size)}
                  to={linkPath(linkId)}
                  removeLabel={t('links.video.device.removeOne')}
                  onDelete={() => {
                    void list.remove(videoId, videos.length === 1, () => removeFromDevice(videoId));
                  }}
                />
              ))
            )}
          </GroupedSection>
          {!loading && (
            <GroupedSection>
              <ConfirmRow
                title={t('links.video.device.removeAll')}
                confirm={{
                  title: t('links.video.device.confirmRemoveAll'),
                  message: t('links.video.device.confirmRemoveAllMessage'),
                  action: t('links.video.device.removeOne'),
                }}
                onConfirm={() => void removeAllFromDevice()}
              />
            </GroupedSection>
          )}
        </Sections>
      )}
    </Page>
  );
}
