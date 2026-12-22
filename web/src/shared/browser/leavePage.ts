/**
 * Leaving the app for a page the server answers, as a full navigation (an Assistant's
 * authorization, spec #167), and loading the app again. The app's own screens move with the
 * router instead. jsdom can't navigate, so tests replace this module.
 */

/** Opens `url` in place of the app. */
export function leavePage(url: string): void {
  window.location.assign(url);
}

/** Loads the app again at the same address. */
export function reloadPage(): void {
  window.location.reload();
}

/**
 * Sends `fields` to `url` as an HTML form `POST` and goes where the answer redirects: the consent
 * screen's answer to the authorization server, which redirects to the Assistant. A field given
 * several values is sent once per value.
 */
export function postPage(url: string, fields: Record<string, string | readonly string[]>): void {
  const form = document.createElement('form');
  form.method = 'post';
  form.action = url;
  for (const [name, value] of Object.entries(fields)) {
    for (const one of typeof value === 'string' ? [value] : value) {
      const input = document.createElement('input');
      input.type = 'hidden';
      input.name = name;
      input.value = one;
      form.append(input);
    }
  }
  document.body.append(form);
  form.submit();
}
