import { api } from '@/shared/api';

/**
 * A Shortcut key (GLOSSARY) as its Member sees it: the phone it is for, and when it was created and
 * last used (`null` before its first call). Never the key itself.
 */
export interface ShortcutKey {
  id: string;
  name: string;
  createdAt: string;
  lastUsedAt: string | null;
}

/** A key just created, with its text: the server never sends it again. */
export interface NewShortcutKey {
  id: string;
  name: string;
  createdAt: string;
  key: string;
}

/** The signed-in Member's keys, the newest first. Online only (S4 exception), as all of these. */
export function fetchShortcutKeys(): Promise<ShortcutKey[]> {
  return api.get<ShortcutKey[]>('/api/shortcut-keys');
}

export function createShortcutKey(name: string): Promise<NewShortcutKey> {
  return api.post<NewShortcutKey>('/api/shortcut-keys', { name });
}

/** Ends the key at once. Idempotent. */
export function revokeShortcutKey(id: string): Promise<void> {
  return api.delete<undefined>(`/api/shortcut-keys/${encodeURIComponent(id)}`);
}
