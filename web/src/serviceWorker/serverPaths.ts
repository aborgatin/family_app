/**
 * Paths the server answers itself, so a navigation there never gets the cached app shell: the
 * API, the actuator, and what an Assistant opens in the browser (spec #167: the OAuth server's
 * authorize, its metadata, the MCP endpoint). The backend's `WebBundleConfig` lists the same.
 */
export const SERVER_PATHS: readonly RegExp[] = [
  /^\/api(\/|$)/,
  /^\/actuator(\/|$)/,
  /^\/oauth2(\/|$)/,
  /^\/\.well-known(\/|$)/,
  /^\/mcp(\/|$)/,
];
