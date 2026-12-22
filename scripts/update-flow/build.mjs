// Builds the web app into <out>/old and <out>/new, for scripts/update-flow-test.sh. The new version
// is this checkout plus one route, NEW_SCREEN. Run from web/.
import { createRequire } from 'node:module';
import path from 'node:path';
import { pathToFileURL } from 'node:url';
import { NEW_SCREEN } from './newScreen.mjs';

const [out] = process.argv.slice(2);
const web = process.cwd();
const { build } = await import(
  pathToFileURL(createRequire(path.join(web, 'package.json')).resolve('vite')).href
);

/** Adds the route before the one that answers every other address. */
const newScreen = {
  name: 'update-flow:new-screen',
  enforce: 'pre',
  transform(code, id) {
    if (!id.endsWith('/src/app/routes.tsx')) return null;
    const route = `{ path: '${NEW_SCREEN.path}', element: <p>${NEW_SCREEN.text}</p> },\n`;
    const changed = code.replace("{ path: '*'", `${route}{ path: '*'`);
    if (changed === code) this.error("no `{ path: '*'` in routes.tsx to add the new route before");
    return changed;
  },
};

const version = (name, plugins) =>
  build({
    root: web,
    logLevel: 'warn',
    plugins,
    build: { outDir: path.join(out, name), emptyOutDir: true },
  });
await Promise.all([version('old', []), version('new', [newScreen])]);
