import { useTranslation } from 'react-i18next';
import { GroupedSection, ListRow } from '@/shared/ui';
import { downloadState, type useAskForVideo } from './useDownloads';
import type { Link } from './useLinks';

/** How each state is called, and what can be done then. */
const STATES = {
  DOWNLOADING: { title: 'links.video.downloading' },
  WAITING_FOR_HOME: { title: 'links.video.waitingForHome' },
  LONG: { title: 'links.video.long', action: 'links.video.download' },
  TOO_LARGE: { title: 'links.video.tooLarge' },
  FAILED: { title: 'links.video.failed', action: 'links.video.retry' },
} as const;

interface VideoDownloadProps {
  link: Link;
  asking: ReturnType<typeof useAskForVideo>;
}

/**
 * In the place of a Link's kept video while there is none: that the server downloads it, that it
 * comes later (once the computer at home is awake, #269), that it failed («Попробовать ещё раз»), is
 * long («Скачать») or too large. Nothing when there is nothing to say, as of a page that isn't a
 * video.
 */
export function VideoDownload({ link, asking }: VideoDownloadProps) {
  const { t } = useTranslation();
  const { looking, failure, ask } = asking;
  const state = downloadState(link);
  if (state === undefined && !looking && failure === undefined) return null;

  const shown = state === undefined ? undefined : STATES[state];
  return (
    <GroupedSection
      messages={[failure !== undefined && { text: t(failure.key, failure.values), tone: 'error' }]}
    >
      {looking && <ListRow title={t('links.video.looking')} />}
      {shown !== undefined && <ListRow title={t(shown.title)} />}
      {shown !== undefined && 'action' in shown && (
        <ListRow accent title={t(shown.action)} onClick={() => void ask()} />
      )}
    </GroupedSection>
  );
}
