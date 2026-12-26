import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { anna, categoryRow, itemRow, listRow, pinRow, sessionHandler } from '@/test/fixtures';
import { fakeTime, fakeTimeUser, pass } from '@/test/fakeTime';
import { bringToForeground } from '@/test/foreground';
import { homeChoiceSwitch, pinnedSection } from '@/test/home';
import { annasFolder, linkRow } from '@/test/links';
import { documentRow, documentsServer, medicineRow } from '@/test/medical';
import { backLink, findTitle, openMoreMenu, pickFromMoreMenu } from '@/test/navBar';
import { network } from '@/test/network';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { backIndicator, LEFT, revealedDelete, swipe, touch, type Point } from '@/test/swipe';
import { reconnect, syncServer } from '@/test/syncServer';
import { zoomPage } from '@/test/zoom';

// Swiping back (spec #321, ticket #322): on a touch screen a swipe to the right anywhere does what
// the screen's back button does. What the browser makes of a real finger (scrolling, zoom) is
// checked in Chromium (the screenshots) and on an iPhone. Tabs are in swipeTabs.test.tsx. Anna is the
// Member on this device.

const groceries = listRow(1, 'Продукты', 'SHOPPING');

beforeEach(() => {
  fakeTime(new Date(2026, 10, 10, 12, 0));
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
});
afterEach(() => {
  vi.useRealTimers();
});

describe('A swipe right', () => {
  it('goes where the back button leads', async () => {
    const app = renderApp('/settings');
    swipe(await findTitle('Настройки'));

    await findTitle('Семья');
    expect(app.location()).toBe('/');
  });

  it.each([
    ['«Закреплённые» on Home', '/', '/'],
    ['«Списки»', '/lists', '/lists'],
  ])('from a List opened from %s goes back there, also after its settings', async (_, at, back) => {
    syncServer.seed('list', [groceries]);
    syncServer.seed('pin', [pinRow(1, groceries.id)]);
    const user = fakeTimeUser();
    const app = renderApp(at);
    const place = at === '/' ? within(await pinnedSection()) : screen;
    await user.click(await place.findByRole('link', { name: /Продукты/ }));
    await findTitle('Продукты');
    await pickFromMoreMenu(user, 'Настройки');

    swipe(await findTitle('Настройки списка'));
    const list = await findTitle('Продукты');
    expect(app.location()).toBe(`/lists/${groceries.id}`);
    swipe(list);

    await waitFor(() => {
      expect(app.location()).toBe(back);
    });
  });

  it('is not the browser’s back: a List opened by its address goes to «Списки»', async () => {
    syncServer.seed('list', [groceries]);
    const app = renderApp('/settings');
    await findTitle('Настройки');
    await act(() => app.router.navigate(`/lists/${groceries.id}`));

    swipe(await findTitle('Продукты'));

    await findTitle('Списки');
    expect(app.location()).toBe('/lists');
  });

  it('leaves a photo shown full screen', async () => {
    const photo = documentRow({ memberId: anna.id }, 'Рецепт', '2026-11-01', {
      contentType: 'image/jpeg',
    });
    syncServer.seed('document', [photo]);
    documentsServer().keep(photo, new Uint8Array([0xff, 0xd8, 0xff]));
    const app = renderApp(`/medical/documents/${photo.id}`);

    swipe(await screen.findByRole('img', { name: 'Рецепт' }));

    await findTitle('Документы');
    expect(app.location()).toBe('/medical/documents');
  });

  it('does nothing on Home and on the login screen, and shows no circle', async () => {
    const app = renderApp('/');
    const home = touch(await findTitle('Семья'), [100, 300]).move(250, 300);
    expect(backIndicator()).toBe('none');
    home.lift();
    await pass(100);
    expect(app.location()).toBe('/');
    app.unmount();

    server.use(sessionHandler({ bootstrapRequired: false, member: null }).handler);
    const loggedOut = renderApp('/login');
    const login = touch(await screen.findByRole('heading', { name: 'Вход' }), [100, 300]);
    login.move(250, 300);
    expect(backIndicator()).toBe('none');
    login.lift();
    await pass(100);
    expect(loggedOut.location()).toBe('/login');
  });
});

/** Settings, whose back button leads Home. */
async function openSettings() {
  const app = renderApp('/settings');
  const title = await findTitle('Настройки');
  return {
    title,
    /** Whether the app went back; otherwise it has stayed on Settings. */
    wentBack: async () => {
      await pass(100);
      return app.location() === '/';
    },
  };
}

describe('Which touches go back', () => {
  it.each<[string, boolean, { from?: Point; by?: Point; ms?: number }]>([
    ['starting 23px from the left edge', false, { from: [23, 300] }],
    ['starting 24px from the left edge', true, { from: [24, 300] }],
    ['79px, slowly', false, { by: [79, 0] }],
    ['80px, slowly', true, { by: [80, 0] }],
    ['39px in 0.3 s', false, { by: [39, 0], ms: 300 }],
    ['40px in 0.3 s', true, { by: [40, 0], ms: 300 }],
    ['40px in 0.301 s', false, { by: [40, 0], ms: 301 }],
    ['twice as far sideways as down', true, { by: [100, 50] }],
    ['less than twice as far sideways as down', false, { by: [100, 51] }],
    ['twice as far sideways as up', true, { by: [100, -50] }],
    ['less than twice as far sideways as up', false, { by: [100, -51] }],
    ['to the left', false, LEFT],
  ])('a swipe %s: %s', async (_, goes, how) => {
    const { title, wentBack } = await openSettings();

    swipe(title, how);

    expect(await wentBack()).toBe(goes);
  });

  it('a finger that sets out down never does, however far sideways it goes then', async () => {
    const { title, wentBack } = await openSettings();

    touch(title, [100, 300]).move(100, 310).move(300, 310).lift();

    expect(await wentBack()).toBe(false);
  });

  it('the direction is open for the first 10px: a finger may tremble down before', async () => {
    const { title, wentBack } = await openSettings();

    touch(title, [100, 300]).move(100, 309).move(300, 309).lift();

    expect(await wentBack()).toBe(true);
  });

  it('a finger that sets out right and then moves in an arc does', async () => {
    const { title, wentBack } = await openSettings();

    touch(title, [100, 300]).move(120, 300).wait(1_000).move(180, 380).lift();

    expect(await wentBack()).toBe(true);
  });

  it('a finger that goes far and comes back does not', async () => {
    const { title, wentBack } = await openSettings();

    const finger = touch(title, [100, 300]).move(340, 300).wait(1_000);
    finger.move(320, 300).lift();

    expect(await wentBack()).toBe(false);
  });

  it('a flick that came back does not either', async () => {
    const { title, wentBack } = await openSettings();

    touch(title, [100, 300]).move(230, 300).move(150, 300).lift();

    expect(await wentBack()).toBe(false);
  });

  it('keeps the page from scrolling once it has set out, and only then', async () => {
    const { title } = await openSettings();
    /** Whether the browser may scroll with this move of the finger. */
    const scrolls = () => fireEvent.touchMove(title);

    const finger = touch(title, [100, 300]).move(105, 300);
    expect(scrolls()).toBe(true);
    finger.move(120, 300);
    expect(scrolls()).toBe(false);
    finger.move(200, 360);
    expect(scrolls()).toBe(false);
    finger.cancel();
    expect(scrolls()).toBe(true);

    const down = touch(title, [100, 300]).move(100, 320);
    expect(scrolls()).toBe(true);
    down.lift();
  });

  it('a second finger on the screen cancels it', async () => {
    const { title, wentBack } = await openSettings();

    const finger = touch(title, [100, 300]).move(250, 300);
    expect(backIndicator()).toBe('blue');
    const second = touch(title, [200, 500], { second: true });
    expect(backIndicator()).toBe('none');
    second.move(350, 500).lift();
    finger.move(260, 300).lift();

    expect(await wentBack()).toBe(false);
  });

  it('the browser taking the touch over cancels it', async () => {
    const { title, wentBack } = await openSettings();

    const finger = touch(title, [100, 300]).move(250, 300);
    finger.cancel();
    expect(backIndicator()).toBe('none');
    finger.lift();

    expect(await wentBack()).toBe(false);
  });

  it('a screen without a back button that opens under the finger ends it', async () => {
    const app = renderApp('/settings');
    const finger = touch(await findTitle('Настройки'), [100, 300]).move(250, 300);
    expect(backIndicator()).toBe('blue');

    await act(() => app.router.navigate('/'));
    await findTitle('Семья');
    finger.move(260, 300);

    expect(backIndicator()).toBe('none');
    finger.lift();
    expect(app.location()).toBe('/');
  });

  it.each(['mouse', 'pen'] as const)('a %s does not', async (pointerType) => {
    const { title, wentBack } = await openSettings();

    const pointer = touch(title, [100, 300], { pointerType }).move(250, 300);
    expect(backIndicator()).toBe('none');
    pointer.lift();

    expect(await wentBack()).toBe(false);
  });
});

describe('The circle at the left edge', () => {
  it('turns blue once letting go goes back, and grey again when the finger returns', async () => {
    const { title } = await openSettings();

    const finger = touch(title, [100, 300]);
    expect(backIndicator()).toBe('none');
    finger.move(109, 300);
    expect(backIndicator()).toBe('none');
    finger.wait(1_000).move(110, 300);
    expect(backIndicator()).toBe('grey');
    finger.move(179, 300);
    expect(backIndicator()).toBe('grey');
    finger.move(180, 300);
    expect(backIndicator()).toBe('blue');
    finger.lift();
    expect(backIndicator()).toBe('none');
  });

  it('is no longer full 16px back from the furthest point, and full again as far on', async () => {
    const { title } = await openSettings();

    const finger = touch(title, [100, 300]).move(300, 300).wait(1_000).move(340, 300);
    finger.move(325, 300);
    expect(backIndicator()).toBe('blue');
    finger.move(324, 300);
    expect(backIndicator()).toBe('grey');
    finger.move(339, 300);
    expect(backIndicator()).toBe('grey');
    finger.move(340, 300);
    expect(backIndicator()).toBe('blue');
    finger.lift();
  });

  it('is blue for a short flick only while it is quick enough, also with the finger still', async () => {
    const { title } = await openSettings();

    const finger = touch(title, [100, 300]).move(140, 300);
    expect(backIndicator()).toBe('blue');
    finger.wait(300);
    expect(backIndicator()).toBe('blue');
    finger.wait(1);
    expect(backIndicator()).toBe('grey');
    finger.lift();
  });

  it('fills as the finger goes, and empties as it comes back', async () => {
    const { title } = await openSettings();
    const fill = () => document.querySelector<HTMLElement>('[data-swipe-fill]')?.style.width;

    const finger = touch(title, [100, 300]).move(120, 300).wait(1_000);
    expect(fill()).toBe('25%');
    finger.move(160, 300);
    expect(fill()).toBe('75%');
    finger.move(180, 300);
    expect(fill()).toBe('100%');
    finger.move(340, 300).move(330, 300);
    expect(fill()).toBe('100%');
    finger.move(300, 300);
    expect(fill()).toBe('50%');
    finger.move(260, 300);
    expect(fill()).toBe('0%');
    finger.move(280, 300);
    expect(fill()).toBe('25%');
    finger.lift();
  });

  it('stays at the height where the finger went down, and not read by screen readers', async () => {
    const { title } = await openSettings();

    const finger = touch(title, [100, 300]).move(200, 320);
    const circle = document.querySelector('[data-swipe-back]');
    expect(circle).toHaveStyle({ top: '300px' });
    expect(circle).toHaveAttribute('aria-hidden', 'true');
    finger.lift();
  });
});

describe('What is under the finger of a swipe', () => {
  beforeEach(() => {
    syncServer.seed('list', [groceries]);
  });
  const findRow = () => screen.findByRole('link', { name: /Продукты/ });

  it('is not opened by a click after it', async () => {
    const app = renderApp('/lists');
    swipe(await findRow());
    // Some browsers make a click of it all the same, on what is under the finger by then.
    fireEvent.click(screen.getByRole('link', { name: 'Настройки' }));

    await findTitle('Семья');
    await pass(100);
    expect(app.location()).toBe('/');
  });

  it('is not opened by a click after one that was too short either, and opens on the next tap', async () => {
    const app = renderApp('/lists');
    const row = await findRow();

    swipe(row, { by: [50, 0] });
    fireEvent.click(row);
    await pass(100);
    expect(app.location()).toBe('/lists');

    // This one made no click: the tap right after it is a tap.
    swipe(row, { by: [50, 0] });
    touch(row, [100, 300]).lift();
    fireEvent.click(row);
    await findTitle('Продукты');
  });

  it('opens without a touch (VoiceOver) after a swipe that made no click', async () => {
    renderApp('/lists');
    const row = await findRow();
    swipe(row, { by: [50, 0] });
    await pass(1_000);

    fireEvent.click(row);

    await findTitle('Продукты');
  });

  it('opens no menu, however long the finger stays', async () => {
    renderApp('/lists');
    const finger = touch(await findRow(), [100, 300]).move(110, 300);

    await pass(1_000);

    expect(screen.queryByRole('menu')).not.toBeInTheDocument();
    expect(backIndicator()).toBe('grey');
    finger.lift();
  });

  it('keeps the menu a long press opened, when the finger then slides', async () => {
    const app = renderApp('/lists');
    const finger = touch(await findRow(), [100, 300]);
    await pass(500);
    expect(await screen.findByRole('menu')).toBeInTheDocument();

    finger.move(250, 300);
    expect(backIndicator()).toBe('none');
    finger.lift();

    await pass(100);
    expect(app.location()).toBe('/lists');
    expect(screen.getByRole('menu')).toBeInTheDocument();
  });
});

describe('A row with «Удалить»', () => {
  const LIST = `/lists/${groceries.id}`;

  beforeEach(() => {
    syncServer.seed('list', [groceries]);
    syncServer.seed('item', [itemRow(1, groceries.id, 'Молоко'), itemRow(2, groceries.id, 'Хлеб')]);
  });
  const findItem = (name: string) => screen.findByRole('textbox', { name: `Товар «${name}»` });

  it('goes back on a swipe right, and does not open', async () => {
    const app = renderApp(LIST);
    const milk = await findItem('Молоко');

    const finger = touch(milk, [100, 300]).move(160, 300).wait(1_000);
    expect(backIndicator()).toBe('grey');
    expect(revealedDelete()).not.toBeInTheDocument();
    finger.move(180, 300);
    expect(backIndicator()).toBe('blue');
    finger.lift();
    fireEvent.click(milk);

    await findTitle('Списки');
    expect(app.location()).toBe('/lists');
  });

  it.each<[string, () => Element | Promise<Element>]>([
    ['on that row', () => findItem('Молоко')],
    ['on another row', () => findItem('Хлеб')],
    ['beside the rows', () => findTitle('Продукты')],
  ])('while open is only closed by a swipe right %s; the next one goes back', async (_, start) => {
    const app = renderApp(LIST);
    swipe(await findItem('Молоко'), LEFT);
    expect(revealedDelete()).toBeInTheDocument();
    const target = await start();

    const finger = touch(target, [100, 300]).move(110, 300).move(250, 300);
    expect(backIndicator()).toBe('none');
    finger.lift();
    expect(revealedDelete()).not.toBeInTheDocument();
    await pass(100);
    expect(app.location()).toBe(LIST);

    swipe(target);
    await findTitle('Списки');
  });

  it('takes a touch that sets out to the left: turning right then never goes back', async () => {
    const app = renderApp(LIST);

    const finger = touch(await findItem('Молоко'), [200, 300]).move(190, 300);
    expect(revealedDelete()).toBeInTheDocument();
    finger.move(390, 300);
    expect(backIndicator()).toBe('none');
    finger.lift();

    await pass(100);
    expect(app.location()).toBe(LIST);
    expect(revealedDelete()).not.toBeInTheDocument();
  });

  it('stays closed under a finger that only trembles left before it goes back', async () => {
    renderApp(LIST);

    const finger = touch(await findItem('Молоко'), [200, 300]).move(191, 300);
    expect(revealedDelete()).not.toBeInTheDocument();
    finger.move(350, 300);
    expect(backIndicator()).toBe('blue');
    finger.lift();

    await findTitle('Списки');
  });

  it.each([
    ['a Category', `${LIST}/categories`, 'Еда'],
    ['a Medicine', '/settings/medicines', 'Нурофен'],
  ])('is the same on the row of %s', async (_, path, name) => {
    syncServer.seed('category', [categoryRow(1, groceries.id, 'Еда', 0)]);
    syncServer.seed('medicine', [medicineRow('Нурофен')]);
    const app = renderApp(path);
    const row = await screen.findByDisplayValue(name);

    swipe(row, LEFT);
    expect(revealedDelete()).toBeInTheDocument();
    swipe(row);
    expect(revealedDelete()).not.toBeInTheDocument();
    await pass(100);
    expect(app.location()).toBe(path);

    swipe(row);
    await waitFor(() => {
      expect(app.location()).not.toBe(path);
    });
  });
});

describe('Swiping back is off', () => {
  const milk = itemRow(1, groceries.id, 'Молоко');
  const LIST = `/lists/${groceries.id}`;

  beforeEach(() => {
    syncServer.seed('list', [groceries]);
    syncServer.seed('item', [milk]);
  });
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  /** A swipe that began on `target` shows no circle and leaves the screen where it is. */
  async function expectOff(app: ReturnType<typeof renderApp>, target: Element) {
    const before = app.location();
    const finger = touch(target, [100, 300]).move(250, 300);
    expect(backIndicator()).toBe('none');
    finger.lift();
    await pass(100);
    expect(app.location()).toBe(before);
  }

  /** The title of the screen on show, also behind a sheet. */
  const title = () => screen.getByRole('heading', { level: 1, hidden: true });

  it('while a menu is open', async () => {
    const user = fakeTimeUser();
    const app = renderApp(LIST);
    await findTitle('Продукты');

    await openMoreMenu(user);
    await expectOff(app, title());
  });

  it('while a question is open', async () => {
    const user = fakeTimeUser();
    const app = renderApp(LIST);
    await findTitle('Продукты');

    await pickFromMoreMenu(user, 'Удалить');
    const question = await screen.findByRole('dialog');
    await expectOff(app, question);

    await user.click(within(question).getByRole('button', { name: 'Отменить' }));
    swipe(title());
    await findTitle('Списки');
  });

  it('while a sheet is open', async () => {
    const user = fakeTimeUser();
    const app = renderApp('/recipes');
    await findTitle('Рецепты');
    await user.click(await screen.findByRole('button', { name: 'Новый рецепт' }));

    await expectOff(app, within(await screen.findByRole('dialog')).getByRole('heading'));
  });

  it('in edit mode, where the back button still works', async () => {
    const user = fakeTimeUser();
    const app = renderApp(LIST);
    await user.click(await screen.findByRole('button', { name: 'Изменить' }));

    await expectOff(app, title());

    await user.click(backLink());
    await findTitle('Списки');
  });

  it('for a touch that starts on a video', async () => {
    const film = linkRow(1, annasFolder.id, 'https://example.com/film', {
      title: 'Фильм',
      videoId: 'v1',
      videoSize: 48_000_000,
    });
    syncServer.seed('folder', [annasFolder]);
    syncServer.seed('link', [film]);
    const app = renderApp(`/links/${film.id}`);
    const name = await findTitle('Фильм');
    await waitFor(() => {
      expect(document.querySelector('video')).not.toBeNull();
    });

    await expectOff(app, document.querySelector('video') as HTMLVideoElement);

    swipe(name);
    await waitFor(() => {
      expect(app.location()).not.toBe(`/links/${film.id}`);
    });
  });

  it('for a touch that starts in the field being edited, not in another one', async () => {
    const app = renderApp(`${LIST}/settings`);
    const field = await screen.findByRole('textbox', { name: 'Название' });
    act(() => {
      field.focus();
    });
    await expectOff(app, field);

    act(() => {
      field.blur();
    });
    swipe(field);
    await findTitle('Продукты');
  });

  it('while text is selected, on the screen or in a field', async () => {
    const app = renderApp(`${LIST}/settings`);
    const field = await screen.findByRole<HTMLInputElement>('textbox', { name: 'Название' });

    window.getSelection()?.selectAllChildren(title());
    await expectOff(app, title());
    window.getSelection()?.removeAllRanges();

    act(() => {
      field.focus();
    });
    field.setSelectionRange(0, 3);
    await expectOff(app, title());

    field.setSelectionRange(3, 3);
    swipe(title());
    await findTitle('Продукты');
  });

  it('while the page is zoomed in', async () => {
    const page = zoomPage(1);
    const app = renderApp(LIST);
    const name = await findTitle('Продукты');

    page.zoomTo(1.5);
    // theme.css gives sideways moves back to the browser meanwhile, to move the page.
    expect(document.documentElement).toHaveAttribute('data-zoomed-in');
    await expectOff(app, name);

    page.zoomTo(1);
    expect(document.documentElement).not.toHaveAttribute('data-zoomed-in');
    swipe(name);
    await findTitle('Списки');
  });

  it('while «Нет связи с сервером» is open, until a tap closes it', async () => {
    const user = fakeTimeUser();
    const app = renderApp(LIST);
    const name = await findTitle('Продукты');
    network.goOffline();
    bringToForeground();
    await user.click(await screen.findByRole('button', { name: 'Нет связи с сервером' }));
    await screen.findByRole('dialog');

    await expectOff(app, name);

    await user.click(name);
    await waitFor(() => {
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    });
    swipe(name);
    await findTitle('Списки');
  });

  it.each<[string, (field: HTMLInputElement) => Element]>([
    [
      'the field being edited has the touch',
      (field) => {
        field.focus();
        return field;
      },
    ],
    [
      'text is selected',
      () => {
        window.getSelection()?.selectAllChildren(title());
        return title();
      },
    ],
    [
      'the page is zoomed in',
      () => {
        zoomPage(1.5);
        return title();
      },
    ],
  ])('while %s, and the back button works right after', async (_, start) => {
    const app = renderApp(`${LIST}/settings`);
    const field = await screen.findByRole<HTMLInputElement>('textbox', { name: 'Название' });
    let target: Element = field;
    act(() => {
      target = start(field);
    });
    await expectOff(app, target);

    // A click with no touch before it: nothing of the swipe may swallow it.
    fireEvent.click(backLink());

    await findTitle('Продукты');
  });

  it('on «Главный экран» only for the drag handles, though it is always in edit mode', async () => {
    const app = renderApp('/settings/modules');
    const row = await homeChoiceSwitch('Разделы');

    await expectOff(app, screen.getByRole('button', { name: 'Переместить «Разделы»' }));

    swipe(row);
    await findTitle('Оформление');
  });
});

describe('What was typed, on a swipe back from outside the field', () => {
  beforeEach(() => {
    syncServer.seed('list', [groceries]);
  });

  async function renameList() {
    const user = fakeTimeUser();
    renderApp(`/lists/${groceries.id}/settings`);
    const field = await screen.findByRole('textbox', { name: 'Название' });
    await user.clear(field);
    await user.type(field, 'Рынок');
    expect(field).toHaveFocus();
    return findTitle('Настройки списка');
  }

  it('is saved from a field that saves itself', async () => {
    swipe(await renameList());

    await findTitle('Рынок');
    await waitFor(() => {
      expect(syncServer.row('list', groceries.id)).toMatchObject({ name: 'Рынок' });
    });
  });

  it('is saved with no connection too, and sent once there is one', async () => {
    const title = await renameList();
    network.goOffline();

    swipe(title);

    await findTitle('Рынок');
    expect(syncServer.row('list', groceries.id)).toMatchObject({ name: 'Продукты' });
    network.goOnline();
    reconnect();
    await waitFor(() => {
      expect(syncServer.row('list', groceries.id)).toMatchObject({ name: 'Рынок' });
    });
  });

  it('is dropped by the password form', async () => {
    const user = fakeTimeUser();
    const app = renderApp('/settings/password');
    const title = await findTitle('Изменить пароль');
    await user.type(screen.getByLabelText('Текущий пароль'), 'старый-пароль');

    swipe(title);

    await findTitle('Профиль');
    await act(() => app.router.navigate('/settings/password'));
    expect(await screen.findByLabelText('Текущий пароль')).toHaveValue('');
  });
});
