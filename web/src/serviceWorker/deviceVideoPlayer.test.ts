import { describe, expect, it } from 'vitest';
import { deviceVideos } from '@/shared/files';
import { playDeviceVideo } from './deviceVideoPlayer';

// Playing a Device copy (spec #290): which pieces answer a range is in videoPieces.test.ts.

async function keepVideo() {
  const pieces = { '0-3-of-10': '0123', '4-7-of-10': '4567', '8-9-of-10': '89' };
  for (const [piece, bytes] of Object.entries(pieces)) {
    await deviceVideos.keep(
      `/device-videos/v1/${piece}`,
      new Response(bytes, { headers: { 'Content-Type': 'video/mp4' } }),
    );
  }
}

describe('Playing a Device copy', () => {
  it('sends the bytes asked for, across pieces, as a server does', async () => {
    await keepVideo();

    const response = await playDeviceVideo('v1', 'bytes=2-8');

    expect(response.status).toBe(206);
    expect(Object.fromEntries(response.headers)).toEqual({
      'accept-ranges': 'bytes',
      'content-length': '7',
      'content-range': 'bytes 2-8/10',
      'content-type': 'video/mp4',
    });
    expect(await response.text()).toBe('2345678');
  });

  it('sends the whole video without a range', async () => {
    await keepVideo();

    const response = await playDeviceVideo('v1', null);

    expect(response.status).toBe(200);
    expect(await response.text()).toBe('0123456789');
  });

  it('says when the range is past the end, and when there is no such copy', async () => {
    await keepVideo();

    const past = await playDeviceVideo('v1', 'bytes=10-');
    expect(past.status).toBe(416);
    expect(past.headers.get('Content-Range')).toBe('bytes */10');
    expect((await playDeviceVideo('v2', 'bytes=0-1')).status).toBe(404);
  });

  it('breaks off when a piece goes while it plays', async () => {
    await keepVideo();
    const response = await playDeviceVideo('v1', 'bytes=0-9');
    await deviceVideos.clear();

    await expect(response.text()).rejects.toThrow();
  });

  it('is under way until all is sent, or the player wants no more', async () => {
    await keepVideo();
    const ended: string[] = [];
    const watch = (name: string) => (sending: Promise<void>) => {
      void sending.then(() => ended.push(name));
    };

    const whole = await playDeviceVideo('v1', 'bytes=0-9', watch('whole'));
    const left = await playDeviceVideo('v1', 'bytes=0-9', watch('left'));
    await Promise.resolve();
    expect(ended).toEqual([]);

    await whole.text();
    expect(ended).toEqual(['whole']);
    await left.body?.cancel();
    expect(ended).toEqual(['whole', 'left']);
  });
});
