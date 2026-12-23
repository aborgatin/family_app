import { isLink } from '@/shared/links';
import { isTooLong } from '@/shared/text';
import type { LinkSourceKind } from '@/shared/ui';

const MAX_ADDRESS = 4000;

/**
 * What is wrong with an address as typed, a field error code (`fieldMessageKey`), or `undefined`
 * for a web address, http or https. Space around it doesn't count.
 */
export function addressProblem(
  typed: string,
): 'required' | 'address.invalid' | 'too_long' | undefined {
  const address = typed.trim();
  if (address === '') return 'required';
  // http(s), a host, no white space: as the server's `links.LinkDetails` checks it.
  if (!isLink(address)) return 'address.invalid';
  return isTooLong(address, MAX_ADDRESS) ? 'too_long' : undefined;
}

/** The sites with an icon of their own, by the end of their host. */
const SITES: readonly { host: string; kind: LinkSourceKind }[] = [
  { host: 'instagram.com', kind: 'instagram' },
  { host: 'youtube.com', kind: 'youtube' },
  { host: 'youtu.be', kind: 'youtube' },
  { host: 't.me', kind: 'telegram' },
  { host: 'telegram.me', kind: 'telegram' },
  { host: 'telegram.org', kind: 'telegram' },
];

/**
 * Where a Link leads: which icon it has, and the site's name, its host without «www.»; no name for
 * a video saved from the phone, which has no address.
 */
export interface LinkSource {
  kind: LinkSourceKind;
  name: string | null;
}

/**
 * The source of a Link, from its web address. The host is taken from the text, not through `URL`, which turns
 * «пример.рф» into «xn--…».
 */
export function linkSource(address: string | null): LinkSource {
  if (address === null) return { kind: 'phone', name: null };
  const authority = /^https?:\/\/([^/?#]*)/i.exec(address)?.[1] ?? '';
  const name = authority
    .replace(/^.*@/, '')
    .replace(/:\d*$/, '')
    .toLowerCase()
    .replace(/^www\./, '');
  const site = SITES.find(({ host }) => name === host || name.endsWith(`.${host}`));
  return { kind: site?.kind ?? 'web', name };
}
