import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { anna, listRow, sessionHandler } from '@/test/fixtures';
import { fakeTime, fakeTimeUser, pass } from '@/test/fakeTime';
import { ideaRow } from '@/test/ideas';
import { annasFolder } from '@/test/links';
import { findNavBarButton, findTitle } from '@/test/navBar';
import { recipeRow } from '@/test/recipes';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { backIndicator, LEFT, swipe, touch, type Point } from '@/test/swipe';
import { syncServer } from '@/test/syncServer';
import { zoomPage } from '@/test/zoom';

// Changing tabs with a swipe (spec #321, ticket #324): on «Списки», «Рецепты» and «Идеи» a swipe
// moves one tab, and a swipe right on the first one goes back. Swiping back itself is in
// swipeBack.test.tsx. Anna is the Member on this device.

beforeEach(() => {
  fakeTime(new Date(2026, 10, 10, 12, 0));
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
});
afterEach(() => {
  vi.useRealTimers();
});

const findTab = (name: string | RegExp) => screen.findByRole('radio', { name });
const tab = (name: string | RegExp) => screen.getByRole('radio', { name });

/** «Списки» on its middle tab, «TODO», so that a swipe to either side has somewhere to go. */
async function openTodo() {
  const app = renderApp('/lists');
  const title = await findTitle('Списки');
  swipe(title, LEFT);
  expect(tab('TODO')).toBeChecked();
  return { app, title };
}

describe('A swipe on «Списки»', () => {
  it('moves one tab, also while a tab is empty, and «+» follows', async () => {
    renderApp('/lists');
    const title = await findTitle('Списки');
    expect(await screen.findByText('Списков пока нет')).toBeInTheDocument();
    expect(tab('Покупки')).toBeChecked();

    swipe(title, LEFT);
    expect(tab('TODO')).toBeChecked();
    expect(await findNavBarButton('Новый TODO-список')).toBeInTheDocument();
    swipe(title, LEFT);
    expect(tab('Желания')).toBeChecked();
    swipe(title);
    expect(tab('TODO')).toBeChecked();
    swipe(title);
    expect(tab('Покупки')).toBeChecked();
  });

  it('is remembered on the device, also after a restart', async () => {
    const { app } = await openTodo();
    app.unmount();

    renderApp('/lists');

    expect(await findTab('TODO')).toBeChecked();
  });

  it('to the right on the first tab goes back, with the circle', async () => {
    const app = renderApp('/lists');

    const finger = touch(await findTitle('Списки'), [100, 300])
      .move(110, 300)
      .wait(1_000);
    expect(backIndicator()).toBe('grey');
    finger.move(180, 300);
    expect(backIndicator()).toBe('blue');
    finger.lift();

    await findTitle('Семья');
    expect(app.location()).toBe('/');
  });

  it('to the left on the last tab does nothing', async () => {
    const { app, title } = await openTodo();
    swipe(title, LEFT);

    swipe(title, LEFT);

    await pass(100);
    expect(tab('Желания')).toBeChecked();
    expect(app.location()).toBe('/lists');
  });

  it.each<[string, Point]>([
    ['left', [150, 300]],
    ['right', [450, 300]],
  ])('to the %s between tabs shows no circle', async (_, to) => {
    const { title } = await openTodo();

    const finger = touch(title, [300, 300]).move(...to);

    expect(backIndicator()).toBe('none');
    finger.lift();
    expect(tab('TODO')).not.toBeChecked();
  });

  it('can start on the segments', async () => {
    renderApp('/lists');
    const wishes = await findTab('Желания');

    swipe(wishes, LEFT);
    // Some browsers make a click of it all the same.
    fireEvent.click(wishes);

    expect(tab('TODO')).toBeChecked();
  });

  it('can start on a button, which it does not press', async () => {
    renderApp('/lists');
    const add = await findNavBarButton('Новый список покупок');

    swipe(add, LEFT);
    fireEvent.click(add);

    await pass(100);
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(tab('TODO')).toBeChecked();
  });

  it.each<[string, boolean, { from?: Point; by: Point; ms?: number }]>([
    ['right, starting 23px from the left edge', false, { from: [23, 300], by: [150, 0] }],
    ['right, starting 24px from the left edge', true, { from: [24, 300], by: [150, 0] }],
    ['79px left, slowly', false, { by: [-79, 0] }],
    ['80px left, slowly', true, { by: [-80, 0] }],
    ['79px right, slowly', false, { by: [79, 0] }],
    ['80px right, slowly', true, { by: [80, 0] }],
    ['39px left in 0.3 s', false, { by: [-39, 0], ms: 300 }],
    ['40px left in 0.3 s', true, { by: [-40, 0], ms: 300 }],
    ['40px left in 0.301 s', false, { by: [-40, 0], ms: 301 }],
    ['left, twice as far as down', true, { by: [-100, 50] }],
    ['left, less than twice as far as down', false, { by: [-100, 51] }],
    ['left, less than twice as far as up', false, { by: [-100, -51] }],
  ])('%s: moves %s', async (_, moves, how) => {
    const { app, title } = await openTodo();

    swipe(title, { from: [200, 300], ...how });

    expect(tab('TODO').matches(':checked')).toBe(!moves);
    expect(app.location()).toBe('/lists');
  });

  it('is none when the finger sets out down, or comes back', async () => {
    const { title } = await openTodo();

    touch(title, [300, 300]).move(300, 310).move(100, 310).lift();
    expect(tab('TODO')).toBeChecked();

    touch(title, [300, 300]).move(150, 300).wait(1_000).move(230, 300).lift();
    expect(tab('TODO')).toBeChecked();
  });

  it('keeps to the side it set out to', async () => {
    const { title } = await openTodo();

    touch(title, [200, 300]).move(190, 300).move(350, 300).lift();
    expect(tab('TODO')).toBeChecked();

    touch(title, [200, 300]).move(210, 300).move(50, 300).lift();
    expect(tab('TODO')).toBeChecked();
  });

  it('moves one tab each when two follow quickly', async () => {
    renderApp('/lists');
    const title = await findTitle('Списки');

    swipe(title, { ...LEFT, ms: 100 });
    swipe(title, { ...LEFT, ms: 100 });

    expect(tab('Желания')).toBeChecked();
  });

  it('that set out between tabs never goes back, whatever tab is chosen meanwhile', async () => {
    const { app, title } = await openTodo();

    const finger = touch(title, [100, 300]).move(250, 300);
    // With a keyboard, say: the finger stays where it is.
    fireEvent.click(tab('Покупки'));
    finger.move(260, 300);
    expect(backIndicator()).toBe('none');
    finger.lift();

    await pass(100);
    expect(app.location()).toBe('/lists');
    expect(tab('Покупки')).toBeChecked();
  });

  it('that set out to go back does so, whatever tab is chosen meanwhile', async () => {
    const app = renderApp('/lists');

    const finger = touch(await findTitle('Списки'), [100, 300]).move(250, 300);
    fireEvent.click(tab('TODO'));
    finger.move(260, 300);
    expect(backIndicator()).toBe('blue');
    finger.lift();

    await findTitle('Семья');
    expect(app.location()).toBe('/');
  });

  it('is cancelled by a second finger or by the browser, and not made by a mouse', async () => {
    const { title } = await openTodo();

    const first = touch(title, [300, 300]).move(150, 300);
    touch(title, [200, 500], { second: true }).move(50, 500).lift();
    first.lift();
    expect(tab('TODO')).toBeChecked();

    const taken = touch(title, [300, 300]).move(150, 300);
    taken.cancel();
    taken.lift();
    expect(tab('TODO')).toBeChecked();

    touch(title, [300, 300], { pointerType: 'mouse' }).move(150, 300).lift();
    expect(tab('TODO')).toBeChecked();
  });
});

describe('A swipe that starts on a List’s row', () => {
  const groceries = listRow(1, 'Продукты', 'SHOPPING');
  const findRow = () => screen.findByRole('link', { name: /Продукты/ });

  beforeEach(() => {
    syncServer.seed('list', [groceries]);
  });

  it('changes the tab and opens neither the List nor its menu', async () => {
    syncServer.seed('list', [listRow(2, 'Дом', 'TODO')]);
    const app = renderApp('/lists');
    const row = await findRow();

    const finger = touch(row, [300, 300]).move(290, 300);
    await pass(1_000);
    expect(screen.queryByRole('menu')).not.toBeInTheDocument();
    finger.move(150, 300).lift();
    expect(tab('TODO')).toBeChecked();
    // Some browsers make a click of it all the same, on the row under the finger by then.
    fireEvent.click(screen.getByRole('link', { name: /Дом/ }));

    await pass(100);
    expect(app.location()).toBe('/lists');
  });

  it('opens no List on the last tab either, where it changes nothing', async () => {
    syncServer.seed('list', [listRow(2, 'Подарки', 'WISH')]);
    const { app, title } = await openTodo();
    swipe(title, LEFT);
    const row = await screen.findByRole('link', { name: /Подарки/ });

    swipe(row, LEFT);
    fireEvent.click(row);

    await pass(100);
    expect(app.location()).toBe('/lists');
    expect(tab('Желания')).toBeChecked();
  });

  it('leaves the long press alone, whose menu then keeps the tab', async () => {
    renderApp('/lists');

    const finger = touch(await findRow(), [300, 300]);
    await pass(500);
    expect(await screen.findByRole('menu')).toBeInTheDocument();
    finger.move(150, 300).lift();

    expect(screen.getByRole('menu')).toBeInTheDocument();
    expect(screen.getByRole('radio', { name: 'Покупки', hidden: true })).toBeChecked();
  });
});

describe('A swipe on «Рецепты»', () => {
  beforeEach(() => {
    syncServer.seed('recipe', [
      recipeRow('Плов', { favourite: true, minutes: 20 }),
      recipeRow('Борщ', { favourite: true, minutes: 90 }),
      recipeRow('Салат', { minutes: 10 }),
    ]);
  });

  it('moves between the two tabs, remembered on the device, and goes back on the first', async () => {
    const app = renderApp('/recipes');
    const title = await findTitle('Рецепты');
    swipe(title, LEFT);
    expect(tab('Избранные')).toBeChecked();
    swipe(title, LEFT);
    expect(tab('Избранные')).toBeChecked();
    app.unmount();

    const again = renderApp('/recipes');
    expect(await findTab('Избранные')).toBeChecked();
    const titleAgain = await findTitle('Рецепты');
    swipe(titleAgain);
    expect(tab('Сохранённые')).toBeChecked();
    swipe(titleAgain);
    await findTitle('Семья');
    expect(again.location()).toBe('/');
  });

  it('keeps the search and the filters, as a tap on the segment does, and leaves the field', async () => {
    const user = fakeTimeUser();
    renderApp('/recipes');
    await user.click(await screen.findByRole('button', { name: 'До 30 мин' }));
    const search = screen.getByRole('searchbox', { name: 'Поиск' });
    await user.type(search, 'л');
    expect(search).toHaveFocus();

    swipe(await findTitle('Рецепты'), LEFT);

    expect(tab('Избранные')).toBeChecked();
    expect(await screen.findByRole('link', { name: /Плов/ })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /Борщ/ })).not.toBeInTheDocument();
    expect(screen.getByRole('searchbox', { name: 'Поиск' })).toHaveValue('л');
    expect(screen.getByRole('searchbox', { name: 'Поиск' })).not.toHaveFocus();
  });
});

describe('A swipe on «Идеи»', () => {
  it('moves between the three tabs, and goes back on the first', async () => {
    syncServer.seed('idea', [ideaRow('Тёмная тема')]);
    const app = renderApp('/ideas');
    expect(await findTab(/^Новые/)).toBeChecked();
    const title = await findTitle('Идеи');

    swipe(title, LEFT);
    expect(tab(/^В работе/)).toBeChecked();
    swipe(title, LEFT);
    expect(tab('Закрытые')).toBeChecked();
    swipe(title, LEFT);
    expect(tab('Закрытые')).toBeChecked();
    swipe(title);
    swipe(title);
    expect(tab(/^Новые/)).toBeChecked();
    swipe(title);

    await findTitle('Семья');
    expect(app.location()).toBe('/');
  });

  it('goes back while there are no segments, and does nothing to the left', async () => {
    const app = renderApp('/ideas');
    const title = await findTitle('Идеи');
    expect(await screen.findByText(/^Идей пока нет/)).toBeInTheDocument();
    expect(screen.queryByRole('radio')).not.toBeInTheDocument();

    swipe(title, LEFT);
    await pass(100);
    expect(app.location()).toBe('/ideas');

    swipe(title);
    await findTitle('Семья');
  });

  it('goes back also when what is under the finger goes, as the first Ideas arrive', async () => {
    syncServer.seed('idea', [ideaRow('Тёмная тема')]);
    const release = syncServer.holdPulls();
    renderApp('/ideas');
    const empty = await screen.findByText(/^Идей пока нет/);

    const finger = touch(empty, [100, 300]).move(150, 300).wait(1_000);
    release();
    await findTab(/^Новые/);
    expect(empty).not.toBeInTheDocument();
    finger.move(180, 300);
    expect(backIndicator()).toBe('blue');
    finger.lift();

    expect(backIndicator()).toBe('none');
    await findTitle('Семья');
  });
});

describe('While the data loads', () => {
  it.each([
    ['/lists', 'Списки', 'TODO'],
    ['/recipes', 'Рецепты', 'Избранные'],
  ])('a swipe on %s changes the tab', async (path, name, next) => {
    const release = syncServer.holdPulls();
    renderApp(path);
    const title = await findTitle(name);
    expect(screen.getByText('Загрузка…')).toBeInTheDocument();

    swipe(title, LEFT);

    expect(tab(next)).toBeChecked();
    release();
  });

  it('a swipe right on «Идеи» goes back', async () => {
    const release = syncServer.holdPulls();
    renderApp('/ideas');
    const title = await findTitle('Идеи');
    expect(screen.getByText('Загрузка…')).toBeInTheDocument();

    swipe(title);

    await findTitle('Семья');
    release();
  });
});

describe('Changing tabs is off', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  /** Swipes on `target` either way: the tab stays «Избранные», the second of two. */
  async function expectOff(target: Element) {
    for (const how of [{}, LEFT]) {
      swipe(target, how);
      await pass(100);
      expect(screen.getByRole('radio', { name: 'Избранные', hidden: true })).toBeChecked();
    }
  }

  async function openFavourites() {
    syncServer.seed('recipe', [recipeRow('Плов', { favourite: true })]);
    renderApp('/recipes');
    const title = await findTitle('Рецепты');
    swipe(title, LEFT);
    await screen.findByRole('link', { name: /Плов/ });
    return title;
  }

  it('while a sheet is open', async () => {
    const user = fakeTimeUser();
    await openFavourites();
    await user.click(await findNavBarButton('Новый рецепт'));

    await expectOff(within(await screen.findByRole('dialog')).getByRole('heading'));
  });

  it('for a touch that starts in the search field being edited', async () => {
    const title = await openFavourites();
    const search = screen.getByRole('searchbox', { name: 'Поиск' });
    act(() => {
      search.focus();
    });

    await expectOff(search);

    swipe(title);
    expect(tab('Сохранённые')).toBeChecked();
  });

  it('while text is selected', async () => {
    const title = await openFavourites();
    window.getSelection()?.selectAllChildren(title);

    await expectOff(title);

    window.getSelection()?.removeAllRanges();
  });

  it('while the page is zoomed in', async () => {
    const title = await openFavourites();
    zoomPage(1.5);

    await expectOff(title);
  });
});

describe('Segments that are a choice, not tabs', () => {
  const groceries = listRow(1, 'Продукты', 'SHOPPING');

  beforeEach(() => {
    syncServer.seed('list', [groceries]);
    syncServer.seed('folder', [annasFolder]);
  });

  it.each([
    ['List settings', `/lists/${groceries.id}/settings`, 'Общий'],
    ['Folder settings', `/links/folders/${annasFolder.id}/settings`, 'Личная'],
  ])('Visibility in %s stays as it was, and a swipe right goes back', async (_, path, chosen) => {
    const app = renderApp(path);
    const segment = await findTab(chosen);
    expect(segment).toBeChecked();

    swipe(segment, LEFT);
    await pass(100);
    expect(segment).toBeChecked();
    expect(app.location()).toBe(path);

    swipe(segment);
    await waitFor(() => {
      expect(app.location()).toBe(path.replace('/settings', ''));
    });
    await act(() => app.router.navigate(path));
    expect(await findTab(chosen)).toBeChecked();
    expect(syncServer.operations('list')).toEqual([]);
    expect(syncServer.operations('folder')).toEqual([]);
  });

  it('a choice in a sheet stays as it was, and so does the tab behind it', async () => {
    const user = fakeTimeUser();
    renderApp('/lists');
    await user.click(await findNavBarButton('Новый список покупок'));
    const sheet = within(await screen.findByRole('dialog'));
    const chosen = () =>
      screen
        .getAllByRole<HTMLInputElement>('radio', { hidden: true })
        .filter((radio) => radio.checked)
        .map((radio) => radio.value);
    const before = chosen();
    expect(before).not.toEqual([]);

    for (const radio of sheet.getAllByRole('radio')) {
      swipe(radio, LEFT);
      expect(chosen()).toEqual(before);
      swipe(radio);
      expect(chosen()).toEqual(before);
    }
  });
});

describe('What a tab holds, under the finger', () => {
  const content = () => document.querySelector<HTMLElement>('[data-tab-content]')?.style.transform;
  const lit = () => document.querySelector<HTMLInputElement>('[data-turning-to]')?.labels?.[0];

  it('follows it, and the next tab lights up once letting go turns to it', async () => {
    renderApp('/lists');
    const finger = touch(await findTitle('Списки'), [300, 300])
      .move(280, 300)
      .wait(1_000)
      .move(221, 340);
    expect(content()).toBe('translateX(-79px)');
    expect(lit()).toBeUndefined();

    finger.move(220, 340);
    expect(content()).toBe('translateX(-80px)');
    expect(lit()).toHaveTextContent('TODO');
    expect(tab('Покупки')).toBeChecked();

    finger.lift();
    expect(content()).toBe('');
    expect(lit()).toBeUndefined();
    expect(tab('TODO')).toBeChecked();
  });

  it('gives little way on the last tab, and returns', async () => {
    const { title } = await openTodo();
    swipe(title, LEFT);

    const finger = touch(title, [300, 300]).move(200, 300);
    expect(content()).toBe('translateX(-20px)');
    expect(lit()).toBeUndefined();

    finger.cancel();
    expect(content()).toBe('');
  });

  it('stays in its place on a swipe back from the first tab', async () => {
    renderApp('/lists');

    const finger = touch(await findTitle('Списки'), [100, 300]).move(250, 300);

    expect(content()).toBe('');
    finger.cancel();
  });
});
