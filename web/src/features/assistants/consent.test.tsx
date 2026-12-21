import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { postPage } from '@/shared/browser';
import { anna, sessionHandler } from '@/test/fixtures';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';

// jsdom can't post a form and follow it: the full navigation is recorded instead.
vi.mock('@/shared/browser', () => ({ leavePage: vi.fn(), postPage: vi.fn() }));

const CONSENT = '/oauth/consent?scope=family%20offline_access&client_id=client-1&state=st-1';

const MEDICAL_CONSENT =
  '/oauth/consent?scope=family%20medical%20offline_access&client_id=client-1&state=st-1';

const MEDICAL_WRITE_CONSENT =
  '/oauth/consent?scope=family%20medical%20medical_write%20offline_access&client_id=client-1&state=st-1';

function client(answer: { assistant: string; loopback: boolean }) {
  server.use(
    http.get('/api/assistants/clients/:clientId', ({ params }) =>
      params.clientId === 'client-1'
        ? HttpResponse.json(answer)
        : HttpResponse.json({ code: 'assistant_client.not_found', params: {} }, { status: 404 }),
    ),
  );
}

/** The consent screen an Assistant's authorization opens (spec #167 "UI and Copy"). */
describe('Connecting an Assistant', () => {
  beforeEach(() => {
    server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  });
  afterEach(() => {
    vi.mocked(postPage).mockReset();
  });

  it('asks the Member to connect Claude from claude.ai', async () => {
    client({ assistant: 'CLAUDE', loopback: false });

    renderApp(CONSENT);

    expect(await screen.findByRole('heading', { name: 'Подключить Claude?' })).toBeInTheDocument();
    expect(screen.getByText('Вы вошли как Анна · запрос от claude.ai')).toBeInTheDocument();
    expect(
      screen.getByText(
        'Claude будет действовать от вашего имени: видеть списки, которые видите вы, детей и, ' +
          'если включены, цели и сферы; создавать списки, добавлять и менять задачи и товары, ' +
          'создавать и менять цели и привычки, отмечать привычки и оценки. ' +
          'Удалять он ничего не может.',
      ),
    ).toBeInTheDocument();
  });

  it('names ChatGPT and chatgpt.com', async () => {
    client({ assistant: 'CHATGPT', loopback: false });

    renderApp(CONSENT);

    expect(await screen.findByRole('heading', { name: 'Подключить ChatGPT?' })).toBeInTheDocument();
    expect(screen.getByText('Вы вошли как Анна · запрос от chatgpt.com')).toBeInTheDocument();
    expect(screen.getByText(/^ChatGPT будет действовать от вашего имени/)).toBeInTheDocument();
  });

  it('says a loopback request comes from a program on this computer: Claude Code', async () => {
    client({ assistant: 'CLAUDE', loopback: true });

    renderApp(CONSENT);

    expect(
      await screen.findByText(
        'Вы вошли как Анна · запрос от программы на этом компьютере (Claude Code)',
      ),
    ).toBeInTheDocument();
  });

  it('says a loopback request of ChatGPT comes from Codex', async () => {
    client({ assistant: 'CHATGPT', loopback: true });

    renderApp(CONSENT);

    expect(
      await screen.findByText('Вы вошли как Анна · запрос от программы на этом компьютере (Codex)'),
    ).toBeInTheDocument();
  });

  it('«Разрешить» sends every requested scope to the authorization server', async () => {
    client({ assistant: 'CLAUDE', loopback: false });
    const user = userEvent.setup();

    renderApp(CONSENT);
    await user.click(await screen.findByRole('button', { name: 'Разрешить' }));

    expect(postPage).toHaveBeenCalledWith('/oauth2/authorize', {
      client_id: 'client-1',
      state: 'st-1',
      scope: ['family', 'offline_access'],
    });
  });

  it('has no «Медкарты» group when the Assistant doesn’t ask for Medical cards', async () => {
    client({ assistant: 'CLAUDE', loopback: false });

    renderApp(CONSENT);

    expect(await screen.findByRole('heading', { name: 'Подключить Claude?' })).toBeInTheDocument();
    expect(screen.queryByRole('switch', { name: 'Чтение' })).not.toBeInTheDocument();
  });

  it('asks about Medical cards with «Чтение» off, saying another adult’s card stays hidden', async () => {
    client({ assistant: 'CLAUDE', loopback: false });

    renderApp(MEDICAL_CONSENT);

    const group = await screen.findByRole('region', { name: 'Медкарты' });
    expect(within(group).getByRole('switch', { name: 'Чтение' })).not.toBeChecked();
    expect(
      screen.getByText(
        'Ваша медкарта и медкарты детей, с документами. Медкарту другого взрослого Claude не увидит.',
      ),
    ).toBeInTheDocument();
  });

  it('«Разрешить» with «Чтение» off leaves Medical cards out', async () => {
    client({ assistant: 'CLAUDE', loopback: false });
    const user = userEvent.setup();

    renderApp(MEDICAL_CONSENT);
    await user.click(await screen.findByRole('button', { name: 'Разрешить' }));

    expect(postPage).toHaveBeenCalledWith('/oauth2/authorize', {
      client_id: 'client-1',
      state: 'st-1',
      scope: ['family', 'offline_access'],
    });
  });

  it('«Разрешить» with «Чтение» on lets the Assistant read Medical cards', async () => {
    client({ assistant: 'CLAUDE', loopback: false });
    const user = userEvent.setup();

    renderApp(MEDICAL_CONSENT);
    await user.click(await screen.findByRole('switch', { name: 'Чтение' }));
    await user.click(screen.getByRole('button', { name: 'Разрешить' }));

    expect(postPage).toHaveBeenCalledWith('/oauth2/authorize', {
      client_id: 'client-1',
      state: 'st-1',
      scope: ['family', 'medical', 'offline_access'],
    });
  });

  it('asks about writing Medical cards with «Запись» off and disabled until «Чтение» is on', async () => {
    client({ assistant: 'CLAUDE', loopback: false });
    const user = userEvent.setup();

    renderApp(MEDICAL_WRITE_CONSENT);

    const group = await screen.findByRole('region', { name: 'Медкарты' });
    const write = within(group).getByRole('switch', { name: 'Запись' });
    expect(write).not.toBeChecked();
    expect(write).toBeDisabled();
    expect(
      screen.getByText(
        'Приёмы, температура, заметки, болезни, наблюдения и документы. Импорт можно отменить в течение 7 дней, остальное Claude не удаляет.',
      ),
    ).toBeInTheDocument();
    await user.click(within(group).getByRole('switch', { name: 'Чтение' }));
    expect(within(group).getByRole('switch', { name: 'Запись' })).toBeEnabled();
  });

  it('«Разрешить» with «Чтение» and «Запись» on lets the Assistant write Medical cards', async () => {
    client({ assistant: 'CLAUDE', loopback: false });
    const user = userEvent.setup();

    renderApp(MEDICAL_WRITE_CONSENT);
    await user.click(await screen.findByRole('switch', { name: 'Чтение' }));
    await user.click(screen.getByRole('switch', { name: 'Запись' }));
    await user.click(screen.getByRole('button', { name: 'Разрешить' }));

    expect(postPage).toHaveBeenCalledWith('/oauth2/authorize', {
      client_id: 'client-1',
      state: 'st-1',
      scope: ['family', 'medical', 'medical_write', 'offline_access'],
    });
  });

  it('turning «Чтение» off again turns «Запись» off and grants neither', async () => {
    client({ assistant: 'CLAUDE', loopback: false });
    const user = userEvent.setup();

    renderApp(MEDICAL_WRITE_CONSENT);
    await user.click(await screen.findByRole('switch', { name: 'Чтение' }));
    await user.click(screen.getByRole('switch', { name: 'Запись' }));
    await user.click(screen.getByRole('switch', { name: 'Чтение' }));

    expect(screen.getByRole('switch', { name: 'Запись' })).not.toBeChecked();
    await user.click(screen.getByRole('button', { name: 'Разрешить' }));
    expect(postPage).toHaveBeenCalledWith('/oauth2/authorize', {
      client_id: 'client-1',
      state: 'st-1',
      scope: ['family', 'offline_access'],
    });
  });

  it('«Разрешить» with only «Чтение» on lets the Assistant read but not write', async () => {
    client({ assistant: 'CLAUDE', loopback: false });
    const user = userEvent.setup();

    renderApp(MEDICAL_WRITE_CONSENT);
    await user.click(await screen.findByRole('switch', { name: 'Чтение' }));
    await user.click(screen.getByRole('button', { name: 'Разрешить' }));

    expect(postPage).toHaveBeenCalledWith('/oauth2/authorize', {
      client_id: 'client-1',
      state: 'st-1',
      scope: ['family', 'medical', 'offline_access'],
    });
  });

  it('«Отмена» sends no scope, which the Assistant gets as a refusal', async () => {
    client({ assistant: 'CLAUDE', loopback: false });
    const user = userEvent.setup();

    renderApp(CONSENT);
    await user.click(await screen.findByRole('button', { name: 'Отмена' }));

    expect(postPage).toHaveBeenCalledWith('/oauth2/authorize', {
      client_id: 'client-1',
      state: 'st-1',
    });
  });

  it('says the request no longer works for a client the server doesn’t know', async () => {
    client({ assistant: 'CLAUDE', loopback: false });

    renderApp('/oauth/consent?scope=family&client_id=other&state=st-1');

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Запрос на подключение не найден. Начните подключение в ассистенте заново.',
    );
    expect(screen.queryByRole('button', { name: 'Разрешить' })).not.toBeInTheDocument();
  });

  it('says the same for a link without its parameters, without asking the server', async () => {
    renderApp('/oauth/consent');

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Запрос на подключение не найден. Начните подключение в ассистенте заново.',
    );
  });

  it('offers to retry when the server can’t be reached', async () => {
    let reachable = false;
    server.use(
      http.get('/api/assistants/clients/:clientId', () =>
        reachable
          ? HttpResponse.json({ assistant: 'CLAUDE', loopback: false })
          : HttpResponse.error(),
      ),
    );
    const user = userEvent.setup();

    renderApp(CONSENT);
    expect(await screen.findByRole('alert')).toHaveTextContent('Нет связи с сервером.');
    reachable = true;
    await user.click(screen.getByRole('button', { name: 'Повторить' }));

    expect(await screen.findByRole('heading', { name: 'Подключить Claude?' })).toBeInTheDocument();
  });

  it('a logged-out Member logs in first and comes back to the request', async () => {
    server.use(
      sessionHandler({ bootstrapRequired: false, member: null }).handler,
      http.post('/api/auth/login', () => HttpResponse.json(anna)),
    );
    client({ assistant: 'CLAUDE', loopback: false });
    document.cookie = 'XSRF-TOKEN=token-from-server';
    const user = userEvent.setup();

    const app = renderApp(CONSENT);
    await user.type(await screen.findByLabelText('Электронная почта'), 'anna@example.com');
    await user.type(screen.getByLabelText('Пароль'), 'secret123');
    await user.click(screen.getByRole('button', { name: 'Войти' }));

    expect(await screen.findByRole('heading', { name: 'Подключить Claude?' })).toBeInTheDocument();
    expect(app.location()).toBe(CONSENT);
    document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT';
  });
});
