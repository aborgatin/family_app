import { useEffect, useSyncExternalStore } from 'react';
import { recipeCovers } from '@/shared/files';
import { coverUrl } from './coversApi';

/*
 * The covers on show: each cover a screen has asked for, read from the device once and held as an
 * object URL, so going back to a screen shows it at once. `null`: this device hasn't got it (yet).
 */
const pictures = new Map<string, string | null>();
const listeners = new Set<() => void>();

function set(coverId: string, picture: string | null) {
  pictures.set(coverId, picture);
  listeners.forEach((listener) => {
    listener();
  });
}

function subscribe(listener: () => void) {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

/** The picture of the cover to show: `undefined` while the device is asked, `null` for none. */
export function useCoverPicture(coverId: string | null): string | null | undefined {
  const picture = useSyncExternalStore(subscribe, () =>
    coverId === null ? null : pictures.get(coverId),
  );
  useEffect(() => {
    if (coverId !== null && picture === undefined) void read(coverId);
  }, [coverId, picture]);
  return picture;
}

async function read(coverId: string) {
  if (await showKept(coverId)) return;
  if (pictures.get(coverId) === undefined) set(coverId, null);
  // It may have been kept just before this said there is none; one kept from now on is `arrived`.
  await showKept(coverId);
}

async function showKept(coverId: string): Promise<boolean> {
  const response = await recipeCovers.get(coverUrl(coverId));
  if (response === undefined) return false;
  const blob = await response.blob();
  if (typeof pictures.get(coverId) !== 'string') set(coverId, URL.createObjectURL(blob));
  return true;
}

/** Whether a screen shows the default picture until this cover arrives. */
export function isAwaited(coverId: string): boolean {
  return pictures.get(coverId) === null;
}

/** The cover is now kept on the device: it takes the place of the default picture. */
export function arrived(coverId: string) {
  if (isAwaited(coverId)) void showKept(coverId);
}

/** Lets go of every picture on show but those `keep` wants. */
export function releasePictures(keep: (coverId: string) => boolean) {
  for (const [coverId, picture] of pictures) {
    if (keep(coverId)) continue;
    pictures.delete(coverId);
    if (picture !== null) URL.revokeObjectURL(picture);
  }
}
