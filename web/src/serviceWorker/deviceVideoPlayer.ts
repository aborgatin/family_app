import { deviceVideos, readRange } from '@/shared/files';

/**
 * Answers a player's request for a Device copy (spec #290) from the pieces kept on the device, with
 * the `Range` header it sent, or `null`. Pieces are read one at a time, as the player takes them, so
 * a large video is never held whole. `whileSending` gets a promise that lasts as long as the sending,
 * so the browser doesn't end the worker in the middle of it.
 */
export async function playDeviceVideo(
  videoId: string,
  range: string | null,
  whileSending: (sending: Promise<void>) => void = () => {},
): Promise<Response> {
  const answer = readRange(videoId, range, (await deviceVideos.urls()) ?? []);
  const { status, contentRange, length, parts } = answer;
  const [first] = parts;
  if (first === undefined) {
    return new Response(null, {
      status,
      headers: contentRange === undefined ? {} : { 'Content-Range': contentRange },
    });
  }

  const type = (await deviceVideos.get(first.url))?.headers.get('Content-Type');
  const left = [...parts];
  let sent = () => {};
  whileSending(
    new Promise((resolve) => {
      sent = resolve;
    }),
  );
  const body = new ReadableStream<Uint8Array>(
    {
      async pull(controller) {
        const part = left.shift();
        if (part === undefined) {
          controller.close();
          sent();
          return;
        }
        const piece = await deviceVideos.get(part.url);
        // Removed meanwhile, or dropped by the system: the player is told, and asks the app.
        if (piece === undefined) {
          sent();
          throw new Error('A piece of the video is gone');
        }
        controller.enqueue(new Uint8Array(await piece.arrayBuffer()).slice(part.from, part.to + 1));
      },
      cancel() {
        sent();
      },
    },
    { highWaterMark: 0 },
  );
  return new Response(body, {
    status,
    headers: {
      'Accept-Ranges': 'bytes',
      'Content-Length': String(length),
      'Content-Type': type ?? 'video/mp4',
      ...(contentRange !== undefined && { 'Content-Range': contentRange }),
    },
  });
}
