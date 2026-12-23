import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { fakeCaches } from '@/test/cacheStorage';
import { COVER_CACHE, coverAddress, coversServer, pictureIn } from '@/test/covers';
import { anna, moduleChoiceRow, sessionHandler } from '@/test/fixtures';
import { bringToForeground } from '@/test/foreground';
import { documentRow, documentsServer } from '@/test/medical';
import { network } from '@/test/network';
import { recipeRow, recipeRows } from '@/test/recipes';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { announceChanges, reconnect, syncServer } from '@/test/syncServer';

// A Recipe's cover (spec #218, ticket #253, ADR-0016): where it shows, how it gets on the device
// ahead of time and stays there offline, and adding, replacing and removing it on the form.

beforeEach(() => {
  localStorage.clear();
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  syncServer.seed('module_choice', [moduleChoiceRow('recipes', { shown: true })]);
});
afterEach(() => {
  vi.useRealTimers();
});

/** Waits for the picture on show inside what `find` gives. */
async function picture(find: () => HTMLElement, shown: string) {
  await waitFor(async () => {
    expect(await pictureIn(find())).toBe(shown);
  });
}

const page = () => screen.getByRole('main');
const link = (name: RegExp) => () => screen.getByRole('link', { name });

/** Waits until exactly these covers are kept on the device. */
async function kept(...coverIds: string[]) {
  await waitFor(() => {
    expect(fakeCaches.urls(COVER_CACHE).sort()).toEqual(coverIds.map(coverAddress).sort());
  });
}

describe('A cover', () => {
  it('shows in the list, in the grid and across the top of its Recipe; others have the default picture', async () => {
    const covers = coversServer();
    const borsch = recipeRow('Борщ', { coverId: covers.keep('борщ') });
    const plov = recipeRow('Плов', { coverId: covers.keep('плов'), favourite: true });
    syncServer.seed('recipe', [
      borsch,
      plov,
      recipeRow('Щи'),
      recipeRow('Уха', { favourite: true }),
    ]);
    const user = userEvent.setup();
    const app = renderApp('/recipes');

    await screen.findByRole('link', { name: /^Борщ/ });
    await picture(link(/^Борщ/), 'борщ');
    await picture(link(/^Щи/), 'default');
    await user.click(screen.getByRole('radio', { name: 'Избранные' }));
    await picture(link(/^Плов/), 'плов');
    await picture(link(/^Уха/), 'default');
    await app.router.navigate(`/recipes/${borsch.id}`);
    await screen.findByRole('heading', { level: 1, name: 'Борщ' });
    await picture(page, 'борщ');
  });

  it('counts as something more than a name or a link', async () => {
    const covers = coversServer();
    const source = 'https://example.com/plov';
    const syrniki = recipeRow('Сырники', { coverId: covers.keep('сырники') });
    syncServer.seed('recipe', [
      recipeRow('Плов', { source, coverId: covers.keep('плов') }),
      recipeRow('Рагу', { source }),
      syrniki,
    ]);
    const app = renderApp('/recipes');

    expect(await recipeRows('Не разобраны')).toEqual(['Рагу']);
    expect(await recipeRows('Сохранённые')).toEqual(['Плов', 'Сырники']);

    await app.router.navigate(`/recipes/${syrniki.id}`);
    await screen.findByRole('heading', { level: 1, name: 'Сырники' });
    expect(screen.queryByText('Пока есть только название.')).not.toBeInTheDocument();
  });

  it('that the browser can’t draw gives way to the default picture', async () => {
    const covers = coversServer();
    const borsch = recipeRow('Борщ', { coverId: covers.keep('борщ') });
    syncServer.seed('recipe', [borsch]);
    renderApp(`/recipes/${borsch.id}`);
    await screen.findByRole('heading', { level: 1, name: 'Борщ' });
    await picture(page, 'борщ');

    fireEvent.error(screen.getByRole('presentation'));

    await picture(page, 'default');
  });
});

describe('Covers on the device', () => {
  it('are fetched ahead, and show after a restart with no connection without having been opened', async () => {
    const covers = coversServer();
    const coverId = covers.keep('борщ');
    const borsch = recipeRow('Борщ', { coverId });
    syncServer.seed('recipe', [borsch]);
    const app = renderApp('/');
    await kept(coverId);
    app.unmount();

    renderApp(`/recipes/${borsch.id}`, { offline: true });

    await screen.findByRole('heading', { level: 1, name: 'Борщ' });
    await picture(page, 'борщ');
    expect(covers.requests).toEqual([coverId]);
  });

  it('are fetched ahead only while the Member has the Module on, and stay once it is off', async () => {
    const covers = coversServer();
    const [first, second] = ['борщ', 'плов'].map((text) => covers.keep(text)) as [string, string];
    const choice = moduleChoiceRow('recipes', { shown: false });
    syncServer.seed('module_choice', [choice]);
    syncServer.seed('recipe', [recipeRow('Борщ', { coverId: first })]);
    renderApp('/recipes');
    await screen.findByRole('link', { name: /^Борщ/ });
    await picture(link(/^Борщ/), 'default');
    expect(covers.requests).toEqual([]);

    syncServer.change('module_choice', choice.id, { shown: true });
    await announceChanges();
    await kept(first);
    await picture(link(/^Борщ/), 'борщ');

    syncServer.change('module_choice', choice.id, { shown: false });
    await announceChanges();
    syncServer.seed('recipe', [recipeRow('Плов', { coverId: second })]);
    await announceChanges();
    await screen.findByRole('link', { name: /^Плов/ });
    await picture(link(/^Плов/), 'default');
    await kept(first);
    expect(covers.requests).toEqual([first]);
  });

  it('are never asked for again while their Recipe names them', async () => {
    const covers = coversServer();
    const coverId = covers.keep('борщ');
    const borsch = recipeRow('Борщ', { coverId });
    syncServer.seed('recipe', [borsch]);
    const app = renderApp('/recipes');
    await kept(coverId);
    app.unmount();
    renderApp('/recipes');
    await screen.findByRole('link', { name: /^Борщ/ });

    // Another cover's arrival shows that the device has looked at them all again.
    const plov = covers.keep('плов');
    syncServer.change('recipe', borsch.id, { name: 'Борщ со сметаной' });
    syncServer.seed('recipe', [recipeRow('Плов', { coverId: plov })]);
    await announceChanges();

    await kept(coverId, plov);
    expect(covers.requests).toEqual([coverId, plov]);
  });

  it('leave it when the other Member replaces or removes them, or deletes their Recipe', async () => {
    const covers = coversServer();
    const [first, second, third, fourth] = ['раз', 'два', 'три', 'четыре'].map((text) =>
      covers.keep(text),
    ) as [string, string, string, string];
    const replaced = recipeRow('Борщ', { coverId: first });
    const removed = recipeRow('Плов', { coverId: second });
    const deleted = recipeRow('Уха', { coverId: third });
    syncServer.seed('recipe', [replaced, removed, deleted]);
    renderApp('/recipes');
    await kept(first, second, third);
    await picture(link(/^Борщ/), 'раз');

    syncServer.change('recipe', replaced.id, { coverId: fourth });
    syncServer.change('recipe', removed.id, { coverId: null });
    syncServer.change('recipe', deleted.id, 'deleted');
    await announceChanges();

    await kept(fourth);
    await picture(link(/^Борщ/), 'четыре');
    await picture(link(/^Плов/), 'default');
  });

  it('and opened Documents don’t take each other away', async () => {
    const covers = coversServer();
    const coverId = covers.keep('борщ');
    const borsch = recipeRow('Борщ', { coverId });
    const document = documentRow({ memberId: anna.id }, 'Рецепт врача', '2026-11-20', {
      contentType: 'image/jpeg',
    });
    syncServer.seed('recipe', [borsch]);
    syncServer.seed('document', [document]);
    documentsServer().keep(document, new Uint8Array([1, 2, 3]));
    const user = userEvent.setup();
    // The Documents screen forgets the files of Documents that are gone.
    const app = renderApp('/medical/documents');
    await user.click(await screen.findByRole('link', { name: /Рецепт врача/ }));
    await screen.findByRole('img', { name: 'Рецепт врача' });
    await kept(coverId);
    expect(fakeCaches.urls('family-app-documents')).toHaveLength(1);

    // And a cover gone makes the device forget the covers no Recipe names.
    syncServer.change('recipe', borsch.id, { coverId: null });
    await announceChanges();
    await kept();
    expect(fakeCaches.urls('family-app-documents')).toHaveLength(1);

    const next = covers.keep('плов');
    syncServer.change('recipe', borsch.id, { coverId: next });
    await announceChanges();
    await kept(next);
    syncServer.change('document', document.id, 'deleted');
    await announceChanges();
    await waitFor(() => {
      expect(fakeCaches.urls('family-app-documents')).toHaveLength(0);
    });
    await kept(next);
    app.unmount();
  });

  it('are fetched once the app is back in the foreground after an interrupted fetch', async () => {
    const covers = coversServer();
    const coverId = covers.keep('борщ');
    const borsch = recipeRow('Борщ', { coverId });
    syncServer.seed('recipe', [borsch]);
    let asked = 0;
    server.use(
      http.get(
        '/api/recipes/covers/:coverId',
        () => {
          asked += 1;
          return HttpResponse.error();
        },
        { once: true },
      ),
    );
    renderApp(`/recipes/${borsch.id}`);
    await screen.findByRole('heading', { level: 1, name: 'Борщ' });
    await waitFor(() => {
      expect(asked).toBe(1);
    });
    await picture(page, 'default');

    bringToForeground();

    await picture(page, 'борщ');
  });

  it('are kept whole or not at all: one cut off half-way is asked for again', async () => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'], shouldAdvanceTime: true });
    const covers = coversServer();
    const coverId = covers.keep('борщ');
    const borsch = recipeRow('Борщ', { coverId });
    syncServer.seed('recipe', [borsch]);
    let cutOff = 0;
    server.use(
      http.get(
        '/api/recipes/covers/:coverId',
        () => {
          const body = new ReadableStream({
            start(controller) {
              controller.enqueue(new TextEncoder().encode('бо'));
            },
            pull(controller) {
              cutOff += 1;
              controller.error(new TypeError('network'));
            },
          });
          return new HttpResponse(body, { headers: { 'Content-Type': 'image/jpeg' } });
        },
        { once: true },
      ),
    );
    renderApp(`/recipes/${borsch.id}`);
    await screen.findByRole('heading', { level: 1, name: 'Борщ' });
    await waitFor(() => {
      expect(cutOff).toBe(1);
    });
    await picture(page, 'default');
    await kept();

    await vi.advanceTimersByTimeAsync(5000);

    await picture(page, 'борщ');
  });

  it('are fetched first for the Recipe that is open', async () => {
    const covers = coversServer();
    const [first, second, third] = ['раз', 'два', 'три'].map((text) => covers.keep(text)) as [
      string,
      string,
      string,
    ];
    const open = recipeRow('Уха', { coverId: third });
    syncServer.seed('recipe', [
      recipeRow('Борщ', { coverId: first }),
      recipeRow('Плов', { coverId: second }),
      open,
    ]);
    const release = covers.holdReads();
    const app = renderApp('/');
    await waitFor(() => {
      expect(covers.requests).toEqual([first]);
    });
    await app.router.navigate(`/recipes/${open.id}`);
    await screen.findByRole('heading', { level: 1, name: 'Уха' });
    await picture(page, 'default');

    release();

    await picture(page, 'три');
    await kept(first, second, third);
    expect(covers.requests).toEqual([first, third, second]);
  });

  it('are asked for again by themselves, and one that is gone doesn’t hold up the others', async () => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'], shouldAdvanceTime: true });
    const covers = coversServer();
    const gone = '00000000-0000-4000-8000-00000000dead';
    const coverId = covers.keep('борщ');
    syncServer.seed('recipe', [
      recipeRow('Уха', { coverId: gone }),
      recipeRow('Борщ', { coverId }),
    ]);
    renderApp('/recipes');

    await kept(coverId);
    await picture(link(/^Уха/), 'default');
    const asked = () => covers.requests.filter((id) => id === gone).length;
    const before = asked();
    await vi.advanceTimersByTimeAsync(6 * 60_000);

    await waitFor(() => {
      expect(asked()).toBeGreaterThan(before);
    });
    expect(covers.requests.filter((id) => id === coverId)).toHaveLength(1);
  });

  it('go when the Member logs out, one still on its way too', async () => {
    const covers = coversServer();
    const first = covers.keep('борщ');
    const recipe = recipeRow('Борщ', { coverId: first });
    syncServer.seed('recipe', [recipe]);
    server.use(http.post('/api/auth/logout', () => new HttpResponse(null, { status: 204 })));
    const user = userEvent.setup();
    renderApp('/settings/profile');
    await kept(first);
    const release = covers.holdReads();
    const second = covers.keep('плов');
    syncServer.seed('recipe', [recipeRow('Плов', { coverId: second })]);
    await announceChanges();
    await waitFor(() => {
      expect(covers.requests).toEqual([first, second]);
    });

    await user.click(await screen.findByRole('button', { name: 'Выйти' }));
    const confirm = await screen.findByRole('dialog', {
      name: 'Выйти из аккаунта на этом устройстве?',
    });
    await user.click(within(confirm).getByRole('button', { name: 'Выйти' }));
    await screen.findByRole('button', { name: 'Войти' });
    release();

    // The answer gets to the device, which keeps nothing of it.
    await new Promise((resolve) => setTimeout(resolve, 50));
    expect(fakeCaches.cacheNames()).not.toContain(COVER_CACHE);
  });
});

describe('The cover on a Recipe’s form', () => {
  const photo = (text: string) => new File([text], 'IMG_0001.jpg', { type: 'image/jpeg' });

  async function openForm(recipe: { id: string }): Promise<UserEvent> {
    syncServer.seed('recipe', [recipe]);
    renderApp(`/recipes/${recipe.id}/edit`);
    await screen.findByLabelText('Фото');
    return userEvent.setup();
  }

  it('is added at once, and replaced by another photo', async () => {
    const covers = coversServer();
    const recipe = recipeRow('Борщ');
    const user = await openForm(recipe);
    await picture(page, 'none');
    expect(screen.queryByRole('button', { name: 'Убрать фото' })).not.toBeInTheDocument();

    await user.upload(screen.getByLabelText('Фото'), photo('борщ'));
    await picture(page, 'борщ');
    await user.upload(screen.getByLabelText('Фото'), photo('борщ в горшке'));
    await picture(page, 'борщ в горшке');

    expect(covers.uploads).toEqual([
      { recipeId: recipe.id, picture: 'борщ' },
      { recipeId: recipe.id, picture: 'борщ в горшке' },
    ]);
    await kept(String(syncServer.row('recipe', recipe.id)?.coverId));
  });

  it('is removed after asking, offline too', async () => {
    const covers = coversServer();
    const coverId = covers.keep('борщ');
    const recipe = recipeRow('Борщ', { coverId });
    const user = await openForm(recipe);
    await picture(page, 'борщ');
    network.goOffline();

    await user.click(screen.getByRole('button', { name: 'Убрать фото' }));
    const confirm = await screen.findByRole('dialog', { name: 'Убрать фото рецепта?' });
    await user.click(within(confirm).getByRole('button', { name: 'Убрать' }));

    await picture(page, 'none');
    await kept();
    reconnect();
    await waitFor(() => {
      expect(syncServer.operations('recipe').map(({ fields }) => fields)).toEqual([
        { coverId: null },
      ]);
    });
  });

  it('needs the internet: offline it says so, and the rest of the Recipe still saves', async () => {
    const covers = coversServer();
    const recipe = recipeRow('Борщ');
    const user = await openForm(recipe);
    network.goOffline();
    const chosen = photo('борщ');

    await user.upload(screen.getByLabelText('Фото'), chosen);

    expect(await screen.findByText('Нужен интернет, чтобы добавить фото')).toBeInTheDocument();
    await user.type(screen.getByLabelText('Минуты'), '90');
    await user.tab();
    reconnect();
    await waitFor(() => {
      expect(syncServer.row('recipe', recipe.id)).toMatchObject({ minutes: 90 });
    });
    expect(covers.uploads).toHaveLength(0);

    // The same photo again, now with a connection.
    await user.upload(screen.getByLabelText('Фото'), chosen);
    await picture(page, 'борщ');
    expect(screen.queryByText('Нужен интернет, чтобы добавить фото')).not.toBeInTheDocument();
  });

  it('is added to a Recipe the server hasn’t heard of yet', async () => {
    const covers = coversServer();
    const user = userEvent.setup();
    const app = renderApp('/recipes');
    await screen.findByText('Сюда попадает всё, что вы сохраняете.');
    syncServer.failSyncOnly();
    await user.click(screen.getByRole('button', { name: 'Новый рецепт' }));
    await user.type(await screen.findByLabelText('Название'), 'Борщ{Enter}');
    const address = (await screen.findByRole('link', { name: 'Борщ' })).getAttribute('href') ?? '';
    await app.router.navigate(`${address}/edit`);
    await screen.findByLabelText('Фото');
    expect(syncServer.rows('recipe')).toEqual([]);
    syncServer.goOnline();

    await user.upload(screen.getByLabelText('Фото'), photo('борщ'));

    await picture(page, 'борщ');
    expect(covers.uploads).toHaveLength(1);
  });

  it.each([
    [413, 'recipe.cover_too_large', 'Фото слишком большое: можно до 20 МБ и до 60 мегапикселей'],
    [415, 'recipe.cover_unsupported_type', 'Подойдёт только фото в формате JPEG или PNG'],
    [404, 'recipe.not_found', 'Такого рецепта нет: возможно, его удалили'],
  ])('shows the server’s %i %s as «%s»', async (status, code, message) => {
    const covers = coversServer();
    covers.failUploadsWith(status, code);
    const user = await openForm(recipeRow('Борщ'));

    await user.upload(screen.getByLabelText('Фото'), photo('борщ'));

    expect(await screen.findByText(message)).toBeInTheDocument();
    expect(screen.getByLabelText('Фото')).toBeInvalid();
  });

  it('refuses a file over 20 MB before uploading it', async () => {
    const covers = coversServer();
    const user = await openForm(recipeRow('Борщ'));

    await user.upload(
      screen.getByLabelText('Фото'),
      new File([new Uint8Array(20 * 1024 * 1024 + 1)], 'IMG.jpg', { type: 'image/jpeg' }),
    );

    expect(await screen.findByText(/^Фото слишком большое/)).toBeInTheDocument();
    expect(covers.uploads).toHaveLength(0);
  });
});
