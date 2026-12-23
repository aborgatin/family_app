import { describe, expect, it } from 'vitest';
import { addressProblem, linkSource } from './linkAddress';

// What the app takes for a web address (the server's `LinkDetails` checks the same) and the source
// a Link's row names (#262).

describe('A Link’s address', () => {
  it.each([
    'https://example.com',
    'http://example.com/a?b=c#d',
    'HTTPS://Example.com/Путь?q=a|b',
    'https://пример.рф:8080',
    '  https://example.com  ',
  ])('takes %s', (address) => {
    expect(addressProblem(address)).toBeUndefined();
  });

  it.each([
    'example.com',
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

  it('asks for one, and refuses one longer than 4000', () => {
    expect(addressProblem('  ')).toBe('required');
    expect(addressProblem(`https://example.com/${'a'.repeat(3980)}`)).toBeUndefined();
    expect(addressProblem(`https://example.com/${'a'.repeat(3981)}`)).toBe('too_long');
    // Counted as the server does: an emoji is one character.
    expect(addressProblem(`https://example.com/${'🎬'.repeat(3980)}`)).toBeUndefined();
    expect(addressProblem(`https://example.com/${'🎬'.repeat(3981)}`)).toBe('too_long');
  });
});

describe('A Link’s source', () => {
  it.each([
    ['https://www.instagram.com/reel/abc', 'instagram', 'instagram.com'],
    ['https://youtu.be/abc', 'youtube', 'youtu.be'],
    ['https://m.youtube.com/watch?v=abc', 'youtube', 'm.youtube.com'],
    ['https://t.me/channel/1', 'telegram', 't.me'],
    ['https://Shop.Example:8080/a', 'web', 'shop.example'],
    ['https://name:word@пример.рф/a', 'web', 'пример.рф'],
    ['https://notyoutube.com/a', 'web', 'notyoutube.com'],
    ['https://youtube.com.example/a', 'web', 'youtube.com.example'],
  ])('%s is %s, «%s»', (address, kind, name) => {
    expect(linkSource(address)).toEqual({ kind, name });
  });
});
