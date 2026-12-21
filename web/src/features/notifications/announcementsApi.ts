import { api } from '@/shared/api';

// The Announcement list is online-only (spec #219 "Data"): fetched when «Что нового» opens, not
// synced and not kept on the device.

/** An Announcement as `GET /api/announcements` answers it. */
export interface ListedAnnouncement {
  id: string;
  title: string;
  body: string;
  /** The screen it is about; absent when it names none. */
  url?: string;
  /** When it arrived on this installation, an ISO instant. */
  arrivedAt: string;
}

/** Every Announcement the installation has, in catalog order. */
export function fetchAnnouncements(): Promise<ListedAnnouncement[]> {
  return api.get<ListedAnnouncement[]>('/api/announcements');
}
