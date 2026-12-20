import { describe, expect, it } from 'vitest';
import { SERVER_PATHS } from './serverPaths';

function servedByTheServer(path: string) {
  return SERVER_PATHS.some((pattern) => pattern.test(path));
}

/** Navigations the worker leaves to the server instead of answering with the cached shell. */
describe('Server paths', () => {
  it('are the API, the actuator and an Assistant’s OAuth and MCP endpoints', () => {
    for (const path of [
      '/api',
      '/api/auth/session',
      '/actuator/health',
      '/oauth2/authorize',
      '/.well-known/oauth-authorization-server',
      '/mcp',
    ]) {
      expect(servedByTheServer(path), path).toBe(true);
    }
  });

  it('leave the app’s own screens to the shell, the consent screen included', () => {
    for (const path of ['/', '/login', '/oauth/consent', '/apiary', '/mcpx', '/lists/1']) {
      expect(servedByTheServer(path), path).toBe(false);
    }
  });
});
