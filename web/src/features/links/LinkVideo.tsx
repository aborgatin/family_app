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
import { formatFileSize } from '@/shared/numbers';
import {
  ConfirmRow,
  FileRow,
  GroupedSection,
  ListRow,
  ProgressRow,
  VideoPlayer,
} from '@/shared/ui';
import { shownName, type Link, type Links } from './useLinks';
import { useVideoUpload } from './useVideoUpload';
import { checkVideo, VIDEO_TYPES, videoUrl } from './videosApi';

const OFFLINE: ErrorMessage = { key: 'links.video.playNeedsInternet', values: {} };

/**
 * The Link's kept video, to play here. It isn't kept on the device (ADR-0015): without a connection
 * the screen says playing needs one, and the player is back with the connection. A video the server
 * can't give, or this browser can't show, says so too; the rest of the Link stays.
 */
export function VideoSection({ link, videoId }: { link: Link; videoId: string }) {
  const { t } = useTranslation();
  const reachable = useServerReachable();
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
    <GroupedSection messages={[{ text: t(stopped.key, stopped.values), announce: true }]}>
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
 * progress and «Отменить загрузку»; a Link with one shows its size and «Удалить видео», which
 * asks. A Link without an address is nothing without its video: only the Link itself is deleted.
 */
export function VideoFields({ link, links }: { link: Link; links: Links }) {
  const { t } = useTranslation();
  const { part, failure, run, cancel } = useVideoUpload();
  if (typeof link.videoId === 'string') {
    return (
      <GroupedSection>
        <ListRow title={t('links.video.label')} value={formatFileSize(link.videoSize ?? 0)} />
        {link.address !== null && (
          <ConfirmRow
            title={t('links.video.delete')}
            confirm={{
              title: t('links.video.confirmDelete'),
              message: t('links.video.confirmDeleteMessage'),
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
