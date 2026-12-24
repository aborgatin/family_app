// Web links in what the Member typed: http(s) addresses only.

/** An http(s) address, up to a space; punctuation at its end belongs to the sentence. */
const LINK = /https?:\/\/\S+?(?=[.,;:!?)»"']*(?:\s|$))/g;

/** The text cut into plain parts and links, in order. */
export function linkParts(text: string): { text: string; link: boolean }[] {
  const parts: { text: string; link: boolean }[] = [];
  let last = 0;
  for (const match of text.matchAll(LINK)) {
    if (match.index > last) parts.push({ text: text.slice(last, match.index), link: false });
    parts.push({ text: match[0], link: true });
    last = match.index + match[0].length;
  }
  if (last < text.length) parts.push({ text: text.slice(last), link: false });
  return parts;
}

/**
 * Whether the text is a link and nothing else. Unlike an address inside a sentence (`linkParts`),
 * it keeps punctuation at its end: the whole text is the address.
 */
export function isLink(text: string): boolean {
  return /^https?:\/\/[^\s/?#]+\S*$/i.test(text);
}

/** A link as it reads: the site and the page, «example.com/borsch». */
export function linkText(link: string): string {
  const [address = link] = link.replace(/^https?:\/\/(www\.)?/i, '').split(/[?#]/);
  return address.replace(/\/$/, '');
}
