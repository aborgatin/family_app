import { useEffect } from 'react';
import { useTranslation } from 'react-i18next';
import { useLocation } from 'react-router';
import { AssistantsSection } from '@/features/assistants';
import { LogoutSection } from '@/features/auth';
import { ChildFieldsSettings } from '@/features/child-fields';
import { ChildrenSettings } from '@/features/children';
import { GoalsSection } from '@/features/goals';
import { IdeasSection } from '@/features/ideas';
import { MedicinesSettings } from '@/features/medical';
import { MembersSettings } from '@/features/members';
import { NotificationsSection, AnnouncementListSection } from '@/features/notifications';
import { Page, Sections } from '@/shared/ui';
import { AppearanceSection } from './AppearanceSection';

/** How long a section linked to is kept in view while the sections above it load their rows. */
const SETTLE_MS = 2000;

/**
 * Scrolls `section` to the top, and again while the page grows or shrinks above it (sections
 * filling in from the local store and the server) for `SETTLE_MS`, until the Member scrolls or
 * types. Returns the cleanup.
 */
function keepInView(section: HTMLElement) {
  const scroll = () => {
    section.scrollIntoView({ block: 'start' });
  };
  scroll();
  const resized = new ResizeObserver(scroll);
  resized.observe(document.body);
  const stop = () => {
    resized.disconnect();
    clearTimeout(timer);
    for (const event of STOP_EVENTS) window.removeEventListener(event, stop);
  };
  const timer = setTimeout(stop, SETTLE_MS);
  for (const event of STOP_EVENTS) window.addEventListener(event, stop, { passive: true });
  return stop;
}

/** What the Member does to scroll on their own. */
const STOP_EVENTS = ['wheel', 'touchstart', 'keydown', 'pointerdown'] as const;

interface SettingsPageProps {
  /** Path of Home, where the screen goes back to. */
  homePath: string;
}

/**
 * The Settings screen (`/settings`), «Настройки»: one page of grouped sections. Only the page
 * lives here; each section's content comes from its own feature. A hash names a section to scroll
 * to (`/settings#assistants`, a section with that `id`), on arriving and on each new link to it.
 */
export function SettingsPage({ homePath }: SettingsPageProps) {
  const { t } = useTranslation();
  const { hash, key } = useLocation();
  useEffect(() => {
    const section = hash === '' ? null : document.getElementById(decodeURIComponent(hash.slice(1)));
    if (section === null) return;
    return keepInView(section);
  }, [hash, key]);
  return (
    <Page title={t('settings.title')} back={{ to: homePath, title: t('app.name') }}>
      <Sections>
        <MembersSettings />
        <ChildrenSettings />
        <ChildFieldsSettings />
        <MedicinesSettings />
        <NotificationsSection />
        <AssistantsSection />
        <GoalsSection />
        <IdeasSection />
        <AppearanceSection />
        <AnnouncementListSection />
        <LogoutSection />
      </Sections>
    </Page>
  );
}
