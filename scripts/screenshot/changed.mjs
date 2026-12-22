// Which routes of the screens file a branch changed, for `--changed`: by their own text, or by that
// of a constant or function they use, directly or through another one, in the screens file or a
// module beside it. It reads text, not the loaded routes: a function in `steps` doesn't show the
// values it was made with (`hideModule("Ссылки")`). It relies on the files' layout: a declaration
// starts in the first column, a route four spaces in.

/** The code without whole-line comments, its line breaks and indents gone. */
const bare = (text) =>
  text
    .split('\n')
    .filter((line) => !/^\s*(\/\/|\/\*|\*)/.test(line))
    .join(' ')
    .replace(/\s+/g, ' ')
    .replace(/([([{]) /g, '$1')
    .replace(/,? ([)\]}])/g, '$1');

/** `text` cut before each line `start` matches; what comes before the first is dropped. */
function pieces(text, start) {
  const found = [];
  for (const line of text.split('\n')) {
    if (start.test(line)) found.push(line);
    else if (found.length) found[found.length - 1] += `\n${line}`;
  }
  return found;
}

/** `sources` (the screens file first) as `{routes, made, withUsed}`; each is described below. */
function read(sources) {
  const declared = new Map();
  for (const source of sources)
    for (const piece of pieces(source, /^(?:export |import |const |let |async |function )/)) {
      const name = /^(?:export )?(?:async )?(?:const|let|function) (\w+)/.exec(piece)?.[1];
      if (name) declared.set(name, bare(piece));
    }
  const list = sources[0].slice(sources[0].indexOf('\nexport default'));
  /** Route name → its text. */
  const routes = new Map();
  /** The texts of the expressions that make routes (`...[…].map(…)`): no route name to read. */
  const made = [];
  for (const piece of pieces(list, /^ {4}(?:\{|\.\.\.)/)) {
    const text = bare(piece);
    const name = /^ ?\{name: ["']([^"']+)["'],/.exec(text)?.[1];
    if (name) routes.set(name, text);
    else made.push(text);
  }
  /** The text with that of everything it uses, sorted by name. */
  const withUsed = (text) => {
    const used = new Map();
    const visit = (code) => {
      for (const [word] of code.matchAll(/\w+/g))
        if (declared.has(word) && !used.has(word)) {
          used.set(word, declared.get(word));
          visit(declared.get(word));
        }
    };
    visit(text);
    return [text, ...[...used.keys()].sort().map((name) => used.get(name))].join('\n');
  };
  return { routes, made, withUsed };
}

/**
 * The routes in `names` (those of the loaded screens file) that differ between two states of the
 * sources, each `[screens file, ...modules beside it]`; a new one counts. A route made by an
 * expression counts when any such expression changed.
 */
export function changedRoutes(before, after, names) {
  const [old, now] = [read(before), read(after)];
  const all = (made, withUsed) => made.map(withUsed).join('\n');
  const madeChanged = all(old.made, old.withUsed) !== all(now.made, now.withUsed);
  return names.filter((name) => {
    if (!now.routes.has(name)) return madeChanged;
    return !old.routes.has(name) || old.withUsed(old.routes.get(name)) !== now.withUsed(now.routes.get(name));
  });
}
