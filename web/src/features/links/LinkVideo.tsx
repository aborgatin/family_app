import { useEffect, useState } from 'react';
import { useTranslation } from 'react-i18next';
import {
  asApiError,
  errorMessage,
  NETWORK_UNAVAILABLE,
  subscribeServerReachable,
  useServerReachable,
  type ErrorMessage,
} from '@/shared/api';
import { deviceVideoUrl } from '@/shared/files';
import { formatFileSize } from '@/shared/numbers';
import {
  ConfirmRow,
  FileRow,
  GroupedSection,
  ListRow,
  ProgressRow,
  VideoPlayer,
} from '@/shared/ui';
import { DeviceVideoRows, useDeviceVideoMessages } from './DeviceVideoRows';
import { removeFromDevice, useCanKeepVideos, useDeviceVideos } from './deviceVideos';
import { shownName, type Link, type Links } from './useLinks';
import { useVideoUpload } from './useVideoUpload';
import { checkVideo, VIDEO_TYPES, videoUrl } from './videosApi';

const OFFLINE: ErrorMessage = { key: 'links.video.playNeedsInternet', values: {} };

/**
 * The Link's kept video, to play here: from its Device copy when there was one as the Link was opened
 * (spec #290), else from the server.
 */
export function VideoSection({ link, videoId }: { link: Link; videoId: string }) {
  const { copies } = useDeviceVideos();
  // A moment, while the copies are read: the player shouldn't begin with the server and then change.
  if (copies === undefined) return null;
  return <Player link={link} videoId={videoId} onDevice={copies.has(videoId)} />;
}

/**
 * Plays the Device copy as long as it is there and works; one that doesn't is dropped, and the
 * server's takes its place. From the server, without a connection the screen says playing needs one
 * (or a Device copy), and the player is back with the connection. A video the server can't give, or
 * this browser can't show, says so too; the rest of the Link stays.
 */
function Player({ link, videoId, onDevice }: { link: Link; videoId: string; onDevice: boolean }) {
  const { t } = useTranslation();
  const canKeep = useCanKeepVideos();
  // One saved while the Member watches doesn't take the player's place.
  const [fromDevice, setFromDevice] = useState(onDevice);
  // Nor does one removed and then saved again.
  if (fromDevice && !onDevice) setFromDevice(false);
  if (fromDevice && onDevice && canKeep) {
    return (
      <VideoPlayer
        key="device"
        src={deviceVideoUrl(videoId)}
        label={shownName(link, t)}
        onError={() => void removeFromDevice(videoId)}
      />
    );
  }
  return <ServerPlayer link={link} videoId={videoId} />;
}

function ServerPlayer({ link, videoId }: { link: Link; videoId: string }) {
  const { t } = useTranslation();
  const reachable = useServerReachable();
  const canKeep = useCanKeepVideos();
  // Only what stops the player: one that plays on from what it has read isn't taken away.
  const [stopped, setStopped] = useState<ErrorMessage | undefined>(reachable ? undefined : OFFLINE);

  // Any answer of the server since: the player may try again.
  useEffect(
    () =>
      subscribeServerReachable((answers) => {
        if (answers) setStopped((before) => (before === OFFLINE ? undefined : before));
      }),
    [],
  );

  // The player doesn't say why it failed: ask the server for the video's first byte.
  async function findOutWhy() {
    try {
      await checkVideo(videoId);
      setStopped({ key: 'links.video.cannotPlay', values: {} });
    } catch (error: unknown) {
      const apiError = asApiError(error);
      setStopped(apiError.code === NETWORK_UNAVAILABLE ? OFFLINE : errorMessage(apiError));
    }
  }

  if (stopped === undefined) {
    return (
      <VideoPlayer
        src={videoUrl(videoId)}
        label={shownName(link, t)}
        onError={() => void findOutWhy()}
      />
    );
  }
  return (
    <GroupedSection
      messages={[
        {
          text:
            stopped === OFFLINE && canKeep
              ? t('links.video.playNeedsInternetOrSaving')
              : t(stopped.key, stopped.values),
          announce: true,
        },
      ]}
    >
      <ListRow
        accent
        title={t('links.video.retry')}
        onClick={() => {
          // The player again; it says again what is wrong. Offline any answer brings it back.
          if (stopped === OFFLINE) checkVideo(videoId).catch(() => undefined);
          else setStopped(undefined);
        }}
      />
    </GroupedSection>
  );
}

/**
 * «Видео» among the Link's details: «Добавить видео» uploads the chosen file at once, with its
 * progress and «Отменить загрузку»; a Link with one shows its size, what this device has of it
 * (`DeviceVideoRows`) and «Удалить видео», which asks. A Link without an address is nothing without its video: only the Link itself is deleted.
 */
export function VideoFields({ link, links }: { link: Link; links: Links }) {
  const { t } = useTranslation();
  const { part, failure, run, cancel } = useVideoUpload();
  const deviceMessages = useDeviceVideoMessages(link.videoId ?? undefined);
  if (typeof link.videoId === 'string') {
    return (
      <GroupedSection messages={deviceMessages}>
        <ListRow title={t('links.video.label')} value={formatFileSize(link.videoSize ?? 0)} />
        {typeof link.videoSize === 'number' && (
          <DeviceVideoRows videoId={link.videoId} size={link.videoSize} />
        )}
        {link.address !== null && (
          <ConfirmRow
            title={t('links.video.delete')}
            confirm={{
              title: t('links.video.confirmDelete'),
              message: t(
                link.folder.visibility === 'SHARED'
                  ? 'links.video.confirmDeleteShared'
                  : 'links.video.confirmDeletePrivate',
              ),
              action: t('ui.delete'),
            }}
            onConfirm={() => void links.removeVideo(link.id)}
          />
        )}
      </GroupedSection>
    );
  }
  if (part !== undefined) {
    return (
      <GroupedSection messages={[{ text: t('links.video.stay') }]}>
        <ProgressRow label={t('links.video.uploading')} part={part} />
        <ListRow destructive title={t('links.video.cancel')} onClick={cancel} />
      </GroupedSection>
    );
  }
  return (
    <GroupedSection
      messages={[
        failure !== undefined && {
          row: 'video',
          text: t(failure.key, failure.values),
          tone: 'error',
          announce: true,
        },
      ]}
    >
      <FileRow
        label={t('links.video.add')}
        name="video"
        accept={VIDEO_TYPES}
        value={t('links.video.choose')}
        atOnce
        onChange={(file) => {
          if (file === undefined) return;
          void run((options) => links.addVideo(link.id, file, options));
        }}
      />
    </GroupedSection>
  );
}
