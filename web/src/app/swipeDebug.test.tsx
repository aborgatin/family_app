import { fireEvent, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { fakeTime } from '@/test/fakeTime';
import { anna, sessionHandler } from '@/test/fixtures';
import { findTitle } from '@/test/navBar';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { touch } from '@/test/swipe';

// «Отладка свайпов» in Settings: every touch in numbers, and what came of it.

beforeEach(() => {
  fakeTime();
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
});
afterEach(() => {
  vi.useRealTimers();
});

const panel = () => document.querySelector('[data-swipe-debug]');

async function openWithDebug() {
  renderApp('/settings');
  const title = await findTitle('Настройки');
  // Read once, as the app starts: still on after another test here.
  const row = screen.getByRole<HTMLInputElement>('switch', { name: 'Отладка свайпов' });
  if (!row.checked) fireEvent.click(row);
  return title;
}

describe('«Отладка свайпов»', () => {
  it('is off until switched on, is kept on the device, and hides the numbers again', async () => {
    renderApp('/settings');
    const row = await screen.findByRole('switch', { name: 'Отладка свайпов' });
    expect(row).not.toBeChecked();
    expect(panel()).toBeNull();

    fireEvent.click(row);
    expect(panel()).toBeInTheDocument();
    expect(localStorage.getItem('family-app.swipe-debug')).toBe('on');

    fireEvent.click(row);
    expect(panel()).toBeNull();
    expect(localStorage.getItem('family-app.swipe-debug')).toBeNull();
  });

  it('counts the way there and back, and what is left until the swipe changes', async () => {
    const title = await openWithDebug();

    const finger = touch(title, [100, 300]).move(120, 300).wait(1_000).move(150, 310);
    expect(panel()).toHaveTextContent('Ещё 30 px');
    finger.move(340, 310).move(300, 310);
    expect(panel()).toHaveTextContent('Отмена: 40 px обратно');
    expect(panel()).toHaveTextContent('Вбок сейчас: 200 px (макс. → 240, ← 0)');
    expect(panel()).toHaveTextContent('Обратно: 40 px · вверх-вниз: 10 px');
    finger.move(250, 310).lift();
    expect(panel()).toHaveTextContent('Не сработало');
  });

  it.each([
    ['начато у самого левого края', [10, 300], [200, 300]],
    ['начато слишком наклонно', [100, 300], [120, 330]],
    ['влево здесь ничего нет', [300, 300], [200, 300]],
  ] as const)('says why a touch is no swipe: %s', async (why, from, to) => {
    const title = await openWithDebug();

    touch(title, from).move(to[0], to[1]).lift();

    expect(panel()).toHaveTextContent(why);
  });

  it('says when the browser took the touch', async () => {
    const title = await openWithDebug();

    touch(title, [100, 300]).move(200, 300).cancel();

    expect(panel()).toHaveTextContent('касание забрал браузер');
  });
});
