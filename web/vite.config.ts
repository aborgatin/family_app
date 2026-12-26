/// <reference types="vitest/config" />
import { fileURLToPath } from 'node:url';
import { minimal2023Preset, type Preset } from '@vite-pwa/assets-generator/config';
import tailwindcss from '@tailwindcss/vite';
import react from '@vitejs/plugin-react';
import { defineConfig, type Plugin } from 'vite';
import { VitePWA, type VitePWAOptions } from 'vite-plugin-pwa';
import ru from './src/shared/i18n/locales/ru.json' with { type: 'json' };

// The backend listens on 8080 locally; override with BACKEND_URL if it runs elsewhere.
const backendUrl = process.env.BACKEND_URL ?? 'http://localhost:8080';

// ---------------------------------------------------------------------------
// PWA (spec #5, PWA)
// ---------------------------------------------------------------------------

// The installed app's name comes from the ru i18n file, so the manifest and index.html follow I2.
const APP_NAME = ru.app.name;
// Colours follow the light tokens in src/shared/ui/theme.css (docs/design.md): the grouped
// background behind the browser UI and the splash screen. index.html switches theme-color to the
// dark background in the dark theme.
const THEME_COLOR = '#f2f2f7';
const BACKGROUND_COLOR = '#f2f2f7';
// The maskable and Apple icons are padded on white, like iOS app icons.
const ICON_PADDING_COLOR = '#ffffff';

// Every icon is exported at build time from the one SVG source: transparent 64/192/512,
// maskable 512, apple-touch-icon 180 and favicon.ico. Maskable and Apple icons sit on white,
// padded so the house stays inside the platform mask.
const iconPreset: Preset = {
  ...minimal2023Preset,
  maskable: { ...minimal2023Preset.maskable, resizeOptions: { background: ICON_PADDING_COLOR } },
  apple: { ...minimal2023Preset.apple, resizeOptions: { background: ICON_PADDING_COLOR } },
};

/**
 * Updates: the new service worker installs in the background, skips waiting and takes over. The
 * open page then reloads itself only at a safe moment, when the app comes back to the foreground
 * (`startAppUpdates` in src/shared/pwa, #126), never under the Member's hands, and without a
 * prompt; at an address it doesn't know, at once (`takeUpdate`, #232).
 *
 * The service worker precaches the built app shell (and shows pushes). It has no runtime caching,
 * and navigations under /api and /actuator are never answered with the cached shell, so the API
 * is always fetched from the network.
 */
const pwaOptions: Partial<VitePWAOptions> = {
  registerType: 'autoUpdate',
  injectRegister: 'script-defer',
  manifest: {
    name: APP_NAME,
    short_name: APP_NAME,
    lang: 'ru',
    start_url: '/',
    scope: '/',
    display: 'standalone',
    theme_color: THEME_COLOR,
    background_color: BACKGROUND_COLOR,
    // Icons are filled in by pwaAssets below.
  },
  pwaAssets: {
    config: false,
    image: 'public/icon.svg',
    preset: iconPreset,
    htmlPreset: '2023',
    overrideManifestIcons: true,
    // index.html has its own theme-color, which its theme script switches with the theme.
    injectThemeColor: false,
  },
  // The worker is our own (src/serviceWorker/sw.ts: precaching, the navigation fallback,
  // skipWaiting and clientsClaim, plus push and notificationclick); the plugin builds it into
  // sw.js and injects the precache list.
  strategies: 'injectManifest',
  srcDir: 'src/serviceWorker',
  filename: 'sw.ts',
  injectManifest: {
    // The manifest is added by the plugin itself.
    globPatterns: ['**/*.{js,css,html,svg,png,ico}'],
  },
};

/** Replaces the %APP_NAME% placeholder in index.html with the name from the ru i18n file. */
function appNameInHtml(): Plugin {
  return {
    name: 'family-app:app-name-in-html',
    transformIndexHtml: (html) => html.replaceAll('%APP_NAME%', APP_NAME),
  };
}

// The commit `scripts/dev.sh --preview` builds; unset in every other build.
const previewCommit = process.env.PREVIEW_COMMIT;

/**
 * `scripts/dev.sh` opened from a phone, at http://192.168…: a browser has no `crypto.randomUUID`
 * there (only on https and localhost), and nothing could be added. Not in the production build.
 */
function randomUuidOverHttp(): Plugin {
  return {
    name: 'family-app:random-uuid-over-http',
    apply: (_, { command }) => command === 'serve' || previewCommit !== undefined,
    transformIndexHtml: () => [
      {
        tag: 'script',
        injectTo: 'head-prepend',
        children:
          'crypto.randomUUID ??= () => "10000000-1000-4000-8000-100000000000".replace(/[018]/g, ' +
          '(c) => (c ^ (crypto.getRandomValues(new Uint8Array(1))[0] & (15 >> (c / 4)))).toString(16));',
      },
    ],
  };
}

/** The commit in a corner of every screen of a `--preview` build: which version a phone has open. */
function commitOnScreen(commit: string): Plugin {
  return {
    name: 'family-app:commit-on-screen',
    transformIndexHtml: () => [
      {
        tag: 'div',
        injectTo: 'body',
        attrs: {
          'aria-hidden': 'true',
          style:
            'position:fixed;left:4px;bottom:2px;z-index:9999;pointer-events:none;' +
            'font:10px monospace;color:gray',
        },
        children: commit,
      },
    ],
  };
}

export default defineConfig({
  plugins: [
    react(),
    tailwindcss(),
    appNameInHtml(),
    randomUuidOverHttp(),
    previewCommit !== undefined && commitOnScreen(previewCommit),
    VitePWA(pwaOptions),
  ],
  resolve: {
    // Mirrors tsconfig "paths". Cross-folder imports use it (M3, see eslint.config.js).
    alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) },
  },
  server: {
    proxy: {
      '/api': { target: backendUrl },
      // Assistants (spec #167): the OAuth server, its metadata and the MCP endpoint.
      '/oauth2': { target: backendUrl },
      '/.well-known': { target: backendUrl },
      '/mcp': { target: backendUrl },
    },
  },
  test: {
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
    // One time zone on every laptop and in CI, ahead of UTC like the family's, so a test can't
    // pass in one zone and fail in another (the M4 retro, #94).
    env: { TZ: 'Europe/Moscow' },
  },
});
