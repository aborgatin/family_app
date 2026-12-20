import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { leavePage } from '@/shared/browser';
import { anna, sessionHandler } from '@/test/fixtures';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';

// jsdom can't leave the page: the full navigation is recorded instead.
vi.mock('@/shared/browser', () => ({ leavePage: vi.fn(), postPage: vi.fn() }));

/** Login continuing to an Assistant's authorization (spec #167 "Who is signing in"). */
describe('Login for an Assistant', () => {
  beforeEach(() => {
    document.cookie = 'XSRF-TOKEN=token-from-server';
    server.use(
      sessionHandler({ bootstrapRequired: false, member: null }).handler,
      http.post('/api/auth/login', () => HttpResponse.json(anna)),
    );
  });
  afterEach(() => {
    vi.mocked(leavePage).mockReset();
    document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT';
  });

  async function logIn() {
    const user = userEvent.setup();
    await user.type(await screen.findByLabelText('Электронная почта'), 'anna@example.com');
    await user.type(screen.getByLabelText('Пароль'), 'secret123');
    await user.click(screen.getByRole('button', { name: 'Войти' }));
  }

  function savedRequest(answer: () => Response) {
    const asked = { count: 0 };
    server.use(
      http.get('/api/assistants/oauth-continue', () => {
        asked.count += 1;
        return answer();
      }),
    );
    return asked;
  }

  it('goes on to the authorization saved before login, as a full page load', async () => {
    savedRequest(() =>
      HttpResponse.json({ url: '/oauth2/authorize?client_id=abc&scope=family%20offline_access' }),
    );

    renderApp('/login?continue=oauth');
    await logIn();

    await vi.waitFor(() => {
      expect(leavePage).toHaveBeenCalledWith(
        `${window.location.origin}/oauth2/authorize?client_id=abc&scope=family%20offline_access`,
      );
    });
  });

  it('refuses a target on another origin and opens Home', async () => {
    savedRequest(() => HttpResponse.json({ url: 'https://evil.example.com/oauth2/authorize' }));

    const app = renderApp('/login?continue=oauth');
    await logIn();

    expect(
      await screen.findByRole('button', { name: 'Добавить список покупок' }),
    ).toBeInTheDocument();
    expect(app.location()).toBe('/');
    expect(leavePage).not.toHaveBeenCalled();
  });

  it('refuses a protocol-relative target too', async () => {
    savedRequest(() => HttpResponse.json({ url: '//evil.example.com/oauth2/authorize' }));

    const app = renderApp('/login?continue=oauth');
    await logIn();

    expect(
      await screen.findByRole('button', { name: 'Добавить список покупок' }),
    ).toBeInTheDocument();
    expect(app.location()).toBe('/');
    expect(leavePage).not.toHaveBeenCalled();
  });

  it('opens Home when nothing was saved', async () => {
    savedRequest(() => new HttpResponse(null, { status: 204 }));

    const app = renderApp('/login?continue=oauth');
    await logIn();

    expect(
      await screen.findByRole('button', { name: 'Добавить список покупок' }),
    ).toBeInTheDocument();
    expect(app.location()).toBe('/');
    expect(leavePage).not.toHaveBeenCalled();
  });

  it('a plain login never asks for a saved authorization', async () => {
    const asked = savedRequest(() => HttpResponse.json({ url: '/oauth2/authorize' }));

    const app = renderApp('/login');
    await logIn();

    expect(
      await screen.findByRole('button', { name: 'Добавить список покупок' }),
    ).toBeInTheDocument();
    expect(app.location()).toBe('/');
    expect(asked.count).toBe(0);
  });
});
