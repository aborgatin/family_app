/** Ends a title the server cut, or one with more lines of the post after it. */
const MORE = '…';

/** Before the account when the title is the whole post, and the description only names whose. */
const ACCOUNT = 'Автор: ';

/** What may follow a whole word, as the server cuts: a space, or the signs before one. */
const WORD_END = /^(?:(?![#@])\p{P})*(?:\s|$)/u;

/**
 * Spaces and signs that parted a text from what was before it. A mention's «@», a «#», the minus of
 * a number, and a quote or a bracket that opens the next words belong to those.
 */
const PARTING =
  /^(?:[\s\u2800|~=]|(?![#@"'\p{Ps}\p{Pi}]|[-–]\d)\p{P}|["'\p{Ps}\p{Pi}](?=[\s\p{P}]|$))+/u;

/**
 * How a page's description goes on after the page's title, for the line under it in a row; `null`
 * when nothing is left. The server makes the description (`PageTexts`) of the whole page title,
 * of `<account>: <post>`, where the title is the post's first line with words, or of the account
 * alone. The last, and one where the title isn't found, come back whole. What both sides keep to is
 * in `shared/cases/pageTexts.json`.
 */
export function descriptionLine(title: string | null, description: string): string | null {
  if (title === null || isAccountAlone(title, description)) return description;
  const words = title.endsWith(MORE) ? title.slice(0, -MORE.length) : title;
  if (words === '') return description;

  const rests = titlePlaces(description)
    .map((place) => description.slice(place))
    .filter((text) => text.startsWith(words))
    .map((text) => text.slice(words.length));
  const rest = rests.find((text) => WORD_END.test(text)) ?? rests[0];
  if (rest === undefined) return description;
  // One long word cut inside: its other half says nothing by itself.
  const afterWord = WORD_END.test(rest) ? rest : rest.replace(/^\S+/, '');
  return afterWord.replace(PARTING, '') || null;
}

/** «Автор: …» and no more; a page's own title may start so too, and then its short title does. */
function isAccountAlone(title: string, description: string): boolean {
  return (
    description.startsWith(ACCOUNT) && !description.includes('\n') && !title.startsWith(ACCOUNT)
  );
}

/** Where the title may start: after the account, which may have a colon too, at a line, at the start. */
function titlePlaces(description: string): number[] {
  const [firstLine = ''] = description.split('\n', 1);
  const afterAccount = [...firstLine.matchAll(/: /g)].map(({ index }) => index + 2);
  const lines = [...description.matchAll(/\n/g)].map(({ index }) => index + 1);
  return [...afterAccount, ...lines, 0];
}
