import { useTranslation } from 'react-i18next';
import { errorMessage } from '@/shared/api';
import { dayOf, longDay } from '@/shared/dates';
import { useLoad } from '@/shared/load';
import {
  EmptyState,
  GroupedSection,
  ListRow,
  LoadingRow,
  Page,
  Sections,
  useFooterLines,
} from '@/shared/ui';
import { fetchAnnouncements, type ListedAnnouncement } from './announcementsApi';

interface WhatsNewPageProps {
  /** Path of Home, where the screen goes back to: it is mostly reached from a push. */
  homePath: string;
}

interface Day {
  /** The local calendar day, `YYYY-MM-DD`. */
  day: string;
  /** The day's header, «21 декабря» or «21 декабря 2025». */
  header: string;
  announcements: ListedAnnouncement[];
}

/**
 * «Что нового» (`/whats-new`; spec #219 "Web client", ticket #220): every Announcement the
 * installation has, grouped by the device's local day it arrived, newest day first, each day in
 * the API's (catalog) order. A row shows the title and the whole text; one that names a screen
 * opens it. Online only.
 */
export function WhatsNewPage({ homePath }: WhatsNewPageProps) {
  const { t } = useTranslation();
  const lines = useFooterLines();
  const { load, retry } = useLoad(fetchAnnouncements);
  const back = { to: homePath, title: t('app.name') };

  if (load.status === 'failed' && load.error.code === 'network.unavailable') {
    return (
      <Page title={t('whatsNew.title')} back={back}>
        <EmptyState>{t('whatsNew.offline')}</EmptyState>
      </Page>
    );
  }
  if (load.status === 'ready' && load.value.length === 0) {
    return (
      <Page title={t('whatsNew.title')} back={back}>
        <EmptyState>{t('whatsNew.empty')}</EmptyState>
      </Page>
    );
  }
  return (
    <Page title={t('whatsNew.title')} back={back}>
      {load.status === 'ready' ? (
        <Sections>
          {byDay(load.value, new Date()).map(({ day, header, announcements }) => (
            <GroupedSection key={day} header={header}>
              {announcements.map((announcement) => (
                <AnnouncementRow key={announcement.id} announcement={announcement} />
              ))}
            </GroupedSection>
          ))}
        </Sections>
      ) : (
        <GroupedSection
          messages={[load.status === 'failed' && lines.failure(errorMessage(load.error), retry)]}
        >
          {load.status === 'loading' && <LoadingRow />}
        </GroupedSection>
      )}
    </Page>
  );
}

function AnnouncementRow({ announcement }: { announcement: ListedAnnouncement }) {
  const { title, body, url } = announcement;
  const text = { title, subtitle: body, wrapTitle: true, wrapSubtitle: 'words' as const };
  return url === undefined ? <ListRow {...text} /> : <ListRow {...text} to={url} />;
}

/** The Announcements by local day, newest day first; within a day, in the order given. */
function byDay(announcements: ListedAnnouncement[], now: Date): Day[] {
  const days = new Map<string, Day>();
  for (const announcement of announcements) {
    const arrived = new Date(announcement.arrivedAt);
    const day = dayOf(arrived);
    let group = days.get(day);
    if (group === undefined) {
      group = { day, header: longDay(arrived, now), announcements: [] };
      days.set(day, group);
    }
    group.announcements.push(announcement);
  }
  return [...days.values()].sort((a, b) => b.day.localeCompare(a.day));
}
