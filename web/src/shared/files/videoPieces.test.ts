import { describe, expect, it } from 'vitest';
import { completeVideos, missingPieces, pieceUrl, readRange } from './videoPieces';

// How a Device copy is cut into pieces (spec #290), and which of them answer a player's range.

const ORIGIN = 'http://localhost:3000';
/** A video of 10 bytes in pieces of 4: 0-3, 4-7 and 8-9. */
const urls = [
  `${ORIGIN}/device-videos/v1/0-3-of-10`,
  `${ORIGIN}/device-videos/v1/4-7-of-10`,
  `${ORIGIN}/device-videos/v1/8-9-of-10`,
];

describe('The pieces of a Device copy', () => {
  it('cover the video, the last one shorter', () => {
    expect(missingPieces('v1', 10, [], 4).map((piece) => ORIGIN + pieceUrl(piece))).toEqual(urls);
  });

  it('are missing until kept, whatever the length they were cut to', () => {
    const missing = missingPieces('v1', 10, urls.slice(0, 1), 5);

    expect(missing.map(({ start, end }) => [start, end])).toEqual([
      [4, 8],
      [9, 9],
    ]);
    expect(missingPieces('v1', 10, urls, 4)).toEqual([]);
  });

  it('fill a hole without reading over what is kept', () => {
    const kept = [urls[0], urls[2]].filter((url) => url !== undefined);

    expect(missingPieces('v1', 10, kept, 100).map(({ start, end }) => [start, end])).toEqual([
      [4, 7],
    ]);
  });

  it('make a copy only when all are there', () => {
    const other = `${ORIGIN}/device-videos/v2/0-4-of-5`;

    expect(completeVideos([...urls, other])).toEqual(
      new Map([
        ['v1', 10],
        ['v2', 5],
      ]),
    );
    expect(completeVideos([other, ...urls.slice(0, 2)])).toEqual(new Map([['v2', 5]]));
    expect(completeVideos([other, ...urls.slice(1)])).toEqual(new Map([['v2', 5]]));
    expect(completeVideos([`${ORIGIN}/something/else`])).toEqual(new Map());
  });
});

describe('A range of a Device copy', () => {
  /** What is answered, each part as `piece start: from-to` within the piece. */
  function asked(range: string | null, kept = urls) {
    const { status, contentRange, length, parts } = readRange('v1', range, kept);
    return {
      status,
      contentRange,
      length,
      parts: parts.map(
        ({ url, from, to }) => `${String(kept.indexOf(url))}: ${String(from)}-${String(to)}`,
      ),
    };
  }

  it.each([
    // The first question of an iPhone.
    ['bytes=0-1', 'bytes 0-1/10', 2, ['0: 0-1']],
    ['bytes=5-6', 'bytes 5-6/10', 2, ['1: 1-2']],
    ['bytes=2-8', 'bytes 2-8/10', 7, ['0: 2-3', '1: 0-3', '2: 0-0']],
    ['bytes=9-9', 'bytes 9-9/10', 1, ['2: 1-1']],
    // Open-ended, past the end, and the last bytes.
    ['bytes=6-', 'bytes 6-9/10', 4, ['1: 2-3', '2: 0-1']],
    ['bytes=8-99', 'bytes 8-9/10', 2, ['2: 0-1']],
    ['bytes=-3', 'bytes 7-9/10', 3, ['1: 3-3', '2: 0-1']],
    ['bytes=-99', 'bytes 0-9/10', 10, ['0: 0-3', '1: 0-3', '2: 0-1']],
  ])('%s is %s', (range, contentRange, length, parts) => {
    expect(asked(range)).toEqual({ status: 206, contentRange, length, parts });
  });

  it.each([null, 'bytes=0-1,4-5', 'bytes=5-2', 'pieces=1-2', 'bytes=-'])(
    'without one it can read (%s) the whole video is answered',
    (range) => {
      expect(asked(range)).toEqual({
        status: 200,
        contentRange: undefined,
        length: 10,
        parts: ['0: 0-3', '1: 0-3', '2: 0-1'],
      });
    },
  );

  it.each(['bytes=10-', 'bytes=10-12', 'bytes=-0'])('%s is past the end', (range) => {
    expect(asked(range)).toEqual({
      status: 416,
      contentRange: 'bytes */10',
      length: 0,
      parts: [],
    });
  });

  it('is not found unless the copy is complete', () => {
    expect(asked('bytes=0-1', urls.slice(0, 2)).status).toBe(404);
    expect(asked('bytes=0-1', []).status).toBe(404);
  });
});
