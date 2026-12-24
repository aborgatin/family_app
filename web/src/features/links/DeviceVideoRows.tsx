import { useTranslation } from 'react-i18next';
import { Icon, ListRow, ProgressRow, type SectionMessage } from '@/shared/ui';
import {
  removeFromDevice,
  saveOnDevice,
  useCanKeepVideos,
  useDeviceVideos,
  type DeviceVideos,
} from './deviceVideos';

type Place = 'unknown' | 'here' | 'saving' | 'waiting' | 'noRoom' | 'failed' | 'none';

/** Where the video is, for this device. */
function placeOf(videoId: string, { copies, queue, failures }: DeviceVideos): Place {
  if (copies === undefined) return 'unknown';
  if (copies.has(videoId)) return 'here';
  const position = queue.findIndex((video) => video.videoId === videoId);
  if (position === 0) return 'saving';
  if (position > 0) return 'waiting';
  return failures.get(videoId) ?? 'none';
}

/** The footer of the section with `DeviceVideoRows`: what the Member should know of the save. */
export function useDeviceVideoMessages(videoId: string | undefined): SectionMessage[] {
  const { t } = useTranslation();
  const videos = useDeviceVideos();
  switch (videoId === undefined ? 'none' : placeOf(videoId, videos)) {
    case 'saving':
      return [
        videos.paused
          ? { text: t('links.video.device.paused') }
          : { text: t('links.video.device.stay') },
      ];
    case 'noRoom':
      return [{ text: t('links.video.device.noRoom'), tone: 'error' }];
    case 'failed':
      return [{ text: t('links.video.device.failed'), tone: 'error' }];
    default:
      return [];
  }
}

/**
 * The rows of a Link's kept video about this device (spec #290): «Сохранить на устройство», how far
 * that is or that it waits its turn, and «На этом устройстве» with «Убрать с устройства», which only
 * takes it off this device and doesn't ask. Nothing where a video can't be kept.
 */
export function DeviceVideoRows({ videoId, size }: { videoId: string; size: number }) {
  const { t } = useTranslation();
  const videos = useDeviceVideos();
  const canKeep = useCanKeepVideos();
  const place = placeOf(videoId, videos);
  if (place === 'unknown' || !canKeep) return null;

  const remove = () => void removeFromDevice(videoId);
  if (place === 'here') {
    return (
      <>
        <ListRow title={t('links.video.device.here')} value={<Icon name="check" size={20} />} />
        <ListRow accent title={t('links.video.device.remove')} onClick={remove} />
      </>
    );
  }
  if (place === 'saving' || place === 'waiting') {
    return (
      <>
        {place === 'saving' ? (
          <ProgressRow label={t('links.video.device.saving')} part={videos.part} />
        ) : (
          <ListRow title={t('links.video.device.waiting')} />
        )}
        <ListRow destructive title={t('links.video.device.cancel')} onClick={remove} />
      </>
    );
  }
  return (
    <ListRow
      accent
      title={t(place === 'failed' ? 'links.video.retry' : 'links.video.device.save')}
      onClick={() => {
        saveOnDevice({ videoId, size });
      }}
    />
  );
}
