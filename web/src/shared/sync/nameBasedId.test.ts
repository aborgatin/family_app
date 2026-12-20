import { describe, expect, it } from 'vitest';
import { nameBasedId } from './nameBasedId';

// UUID v5 (RFC 9562): the ids Python's `uuid.uuid5` gives for the same namespace and name.
describe('nameBasedId', () => {
  it('is the UUID v5 of the name in the namespace', () => {
    expect(nameBasedId('6ba7b810-9dad-11d1-80b4-00c04fd430c8', 'python.org')).toBe(
      '886313e1-3b8a-5372-9b90-0c9aee199e5d',
    );
  });

  it('hashes a name longer than one SHA-1 block', () => {
    expect(
      nameBasedId('6ba7b811-9dad-11d1-80b4-00c04fd430c8', `https://example.org/${'x'.repeat(100)}`),
    ).toBe('c292cce9-0f34-50c0-bcf6-9ef76f6350a6');
  });
});
