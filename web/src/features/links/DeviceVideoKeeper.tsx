import { useEffect } from 'react';
import { usePulledRows } from '@/shared/sync';
import { keepOnly, startDeviceVideos, useDeviceVideos } from './deviceVideos';

/**
 * Saves the videos a Member asked to have on this device, whatever screen is open, and drops those
 * whose Link the Member doesn't have any more (`deviceVideos.ts`). Shows nothing; mount it once, for
 * the whole app. Before a pull has brought the Links nothing is dropped.
 */
export function DeviceVideoKeeper() {
  const links = usePulledRows('link') as { videoId?: string | null }[] | undefined;
  const ready = useDeviceVideos().copies !== undefined;
  useEffect(() => startDeviceVideos(), []);
  useEffect(() => {
    if (!ready || links === undefined) return;
    void keepOnly(new Set(links.flatMap(({ videoId }) => videoId ?? [])));
  }, [ready, links]);
  return null;
}
