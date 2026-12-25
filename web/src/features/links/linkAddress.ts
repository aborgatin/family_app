import { isLink } from '@/shared/links';
import { isTooLong } from '@/shared/text';
import type { LinkSourceKind } from '@/shared/ui';

const MAX_ADDRESS = 4000;

/** A site without its «https://», as people type it: «youtu.be/dune», «пример.рф:8080». */
const BARE_SITE = /^[\p{L}\p{N}-]+(\.[\p{L}\p{N}-]+)*\.\p{L}[\p{L}\p{N}-]+(:\d+)?([/?#]\S*)?$/u;

/** The address as it is saved: without the space around it, with the «https://» left out. */
export function fullAddress(typed: string): string {
  const address = typed.trim();
  return BARE_SITE.test(address) ? `https://${address}` : address;
}

/**
 * What is wrong with an address as typed, a field error code (`fieldMessageKey`), or `undefined`
 * for one that can be saved as `fullAddress`.
 */
export function addressProblem(
  typed: string,
): 'required' | 'address.invalid' | 'too_long' | undefined {
  const address = fullAddress(typed);
  if (address === '') return 'required';
  // http(s), a host, no white space: as the server's `links.LinkDetails` checks it.
  if (!isLink(address)) return 'address.invalid';
  return isTooLong(address, MAX_ADDRESS) ? 'too_long' : undefined;
}

/** The sites with an icon of their own, by the end of their host; `name`: shown instead of it. */
const SITES: readonly { host: string; kind: LinkSourceKind; name?: string }[] = [
  { host: 'instagram.com', kind: 'instagram' },
  { host: 'instagr.am', kind: 'instagram' },
  { host: 'youtube.com', kind: 'youtube' },
  { host: 'youtu.be', kind: 'youtube' },
  { host: 't.me', kind: 'telegram' },
  { host: 'telegram.me', kind: 'telegram' },
  { host: 'telegram.org', kind: 'telegram' },
  { host: 'threads.com', kind: 'threads', name: 'Threads' },
  { host: 'threads.net', kind: 'threads', name: 'Threads' },
];

/**
 * Where a Link leads: which icon it has, and the site's name, its host without «www.» unless
 * `SITES` names it; no name for a video saved from the phone, which has no address.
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
  const host = authority
    .replace(/^.*@/, '')
    .replace(/:\d*$/, '')
    .toLowerCase()
    .replace(/^www\./, '');
  const site = SITES.find((known) => host === known.host || host.endsWith(`.${known.host}`));
  return { kind: site?.kind ?? 'web', name: site?.name ?? host };
}
