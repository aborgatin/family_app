import { describe, expect, it } from 'vitest';
import { i18n } from '@/shared/i18n';
import { addressProblem, fullAddress, linkSource, mayHaveArticle, sourceName } from './linkAddress';

// What the app takes for a web address (the server's `LinkDetails` checks the same) and the source
// a Link's row names (#262).

describe('A Link’s address', () => {
  it.each([
    'https://example.com',
    'http://example.com/a?b=c#d',
    'HTTPS://Example.com/Путь?q=a|b',
    'https://пример.рф:8080',
    '  https://example.com  ',
    'example.com',
  ])('takes %s', (address) => {
    expect(addressProblem(address)).toBeUndefined();
  });

  it.each([
    'дюна',
    'example.',
    'anna@example.com',
    '//example.com',
    'example.com/a b',
    'ftp://example.com',
    'javascript:alert(1)',
    'https://',
    'https:///path',
    'https://?q=1',
    'https://example.com/a b',
    'Смотри https://example.com',
  ])('refuses %s', (address) => {
    expect(addressProblem(address)).toBe('address.invalid');
  });

  it.each([
    ['youtu.be/dune', 'https://youtu.be/dune'],
    [' www.example.com ', 'https://www.example.com'],
    ['Пример.рф:8080?q=1', 'https://Пример.рф:8080?q=1'],
    ['http://example.com', 'http://example.com'],
    [' HTTPS://example.com ', 'HTTPS://example.com'],
    ['дюна', 'дюна'],
    ['1.5', '1.5'],
  ])('is saved in full: «%s» as «%s»', (typed, full) => {
    expect(fullAddress(typed)).toBe(full);
  });

  it('asks for one, and refuses one longer than 4000', () => {
    expect(addressProblem('  ')).toBe('required');
    expect(addressProblem(`https://example.com/${'a'.repeat(3980)}`)).toBeUndefined();
    expect(addressProblem(`https://example.com/${'a'.repeat(3981)}`)).toBe('too_long');
    // With the https:// it is saved with.
    expect(addressProblem(`example.com/${'a'.repeat(3981)}`)).toBe('too_long');
    // Counted as the server does: an emoji is one character.
    expect(addressProblem(`https://example.com/${'🎬'.repeat(3980)}`)).toBeUndefined();
    expect(addressProblem(`https://example.com/${'🎬'.repeat(3981)}`)).toBe('too_long');
  });
});

describe('A Link’s source', () => {
  it.each([
    ['https://www.instagram.com/reel/abc', 'instagram', 'instagram.com'],
    ['https://instagr.am/p/abc', 'instagram', 'instagr.am'],
    ['https://youtu.be/abc', 'youtube', 'youtu.be'],
    ['https://m.youtube.com/watch?v=abc', 'youtube', 'm.youtube.com'],
    ['https://t.me/channel/1', 'telegram', 't.me'],
    ['https://www.threads.com/@olga.hike/post/abc', 'threads', 'threads.com'],
    ['https://threads.com/share/abc', 'threads', 'threads.com'],
    ['https://www.threads.net/t/abc', 'threads', 'threads.net'],
    ['http://Threads.net/@olga.hike', 'threads', 'threads.net'],
    ['https://notthreads.com/a', 'web', 'notthreads.com'],
    // Telegram's own site, which has no posts.
    ['https://telegram.org/blog/a', 'web', 'telegram.org'],
    ['https://Shop.Example:8080/a', 'web', 'shop.example'],
    ['https://name:word@пример.рф/a', 'web', 'пример.рф'],
    ['https://notyoutube.com/a', 'web', 'notyoutube.com'],
    ['https://youtube.com.example/a', 'web', 'youtube.com.example'],
  ])('%s is %s, «%s»', (address, kind, host) => {
    expect(linkSource(address)).toEqual({ kind, host });
  });

  it.each([
    ['https://www.instagram.com/p/abc', 'Instagram'],
    ['https://instagr.am/p/abc', 'Instagram'],
    ['https://t.me/channel/1', 'Telegram'],
    ['https://telegram.me/channel/1', 'Telegram'],
    ['https://telegram.org/blog/a', 'telegram.org'],
    ['https://threads.com/share/abc', 'Threads'],
    ['https://www.threads.net/t/abc', 'Threads'],
    ['https://www.youtube.com/watch?v=abc', 'youtube.com'],
    ['https://example.com/a', 'example.com'],
    [null, 'С телефона'],
  ])('%s is called «%s»', (address, name) => {
    expect(sourceName(address, i18n.t)).toBe(name);
  });

  it.each([
    ['https://example.com/a', true],
    ['https://telegram.org/blog/a', true],
    ['https://notyoutube.com/a', true],
    ['https://t.me/channel', false],
    ['https://www.instagram.com/olga.hike/', false],
    ['https://www.threads.com/@olga.hike', false],
    ['https://youtu.be/abc', false],
    ['https://m.youtube.com/watch?v=abc', false],
    [null, false],
  ])('%s may have an article: %s', (address, may) => {
    expect(mayHaveArticle(address)).toBe(may);
  });
});
