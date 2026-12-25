import { fireEvent, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { fakeTime } from '@/test/fakeTime';
import { LEFT, revealedDelete, swipe, touch } from '@/test/swipe';
import { SwipeToDelete } from './SwipeToDelete';

// The row alone. With swiping back on the app's screens: app/swipeBack.test.tsx.

beforeEach(() => {
  fakeTime();
});
afterEach(() => {
  vi.useRealTimers();
});

const onDelete = vi.fn();
const onTap = vi.fn();

function row(disabled = false) {
  return (
    <>
      <SwipeToDelete label="Удалить" onDelete={onDelete} disabled={disabled}>
        <button type="button" onClick={onTap}>
          Молоко
        </button>
      </SwipeToDelete>
      <p>Рядом</p>
    </>
  );
}

const milk = () => screen.getByRole('button', { name: 'Молоко' });

describe('SwipeToDelete', () => {
  beforeEach(() => {
    onDelete.mockClear();
    onTap.mockClear();
  });

  function renderOpen() {
    const { rerender } = render(row());
    swipe(milk(), LEFT);
    expect(revealedDelete()).toBeInTheDocument();
    return rerender;
  }

  it('reveals «Удалить» on a swipe left, and deletes only on a tap on it', () => {
    renderOpen();
    expect(onDelete).not.toHaveBeenCalled();

    fireEvent.click(screen.getByRole('button', { name: 'Удалить' }));

    expect(onDelete).toHaveBeenCalledOnce();
    expect(revealedDelete()).not.toBeInTheDocument();
  });

  it('closes on a tap on the row, which does nothing else; the next tap is the row’s', () => {
    renderOpen();

    touch(milk(), [100, 300]).lift();
    fireEvent.click(milk());
    expect(revealedDelete()).not.toBeInTheDocument();
    expect(onTap).not.toHaveBeenCalled();

    touch(milk(), [100, 300]).lift();
    fireEvent.click(milk());
    expect(onTap).toHaveBeenCalledOnce();
  });

  it('closes on a touch elsewhere', () => {
    renderOpen();

    touch(screen.getByText('Рядом'), [100, 600]).lift();

    expect(revealedDelete()).not.toBeInTheDocument();
  });

  it('closes on a swipe right', () => {
    renderOpen();

    swipe(milk());

    expect(revealedDelete()).not.toBeInTheDocument();
  });

  it('closes on a swipe right that starts on «Удалить», and deletes nothing', () => {
    renderOpen();
    const button = screen.getByRole('button', { name: 'Удалить' });

    const finger = touch(button, [300, 300]).move(310, 300).move(389, 300);
    // Some browsers make a click of a swipe all the same.
    finger.lift();
    fireEvent.click(button);

    expect(revealedDelete()).not.toBeInTheDocument();
    expect(onDelete).not.toHaveBeenCalled();
  });

  it.each<[string, () => HTMLElement]>([
    ['the row', milk],
    ['«Удалить»', () => screen.getByRole('button', { name: 'Удалить' })],
  ])('closes on a short quick flick right on %s, and deletes nothing', (_, start) => {
    renderOpen();
    const target = start();

    swipe(target, { by: [42, 0], ms: 100 });
    expect(revealedDelete()).not.toBeInTheDocument();
    fireEvent.click(target);

    expect(onDelete).not.toHaveBeenCalled();
    expect(onTap).not.toHaveBeenCalled();
  });

  it.each<[string, (finger: ReturnType<typeof touch>) => void]>([
    [
      'goes as far slowly',
      (finger) => {
        finger.move(142, 300).wait(301).lift();
      },
    ],
    [
      'flicks and comes back',
      (finger) => {
        finger.move(180, 300).move(139, 300).lift();
      },
    ],
    [
      'flicks, but the browser takes the touch over',
      (finger) => {
        finger.move(142, 300).cancel();
      },
    ],
  ])('stays open when a finger %s', (_, lead) => {
    renderOpen();

    lead(touch(milk(), [100, 300]));

    expect(revealedDelete()).toBeInTheDocument();
  });

  it('takes a tap right after a swipe that closed it as the row’s', () => {
    renderOpen();
    swipe(milk());

    touch(milk(), [100, 300]).lift();
    fireEvent.click(milk());

    expect(onTap).toHaveBeenCalledOnce();
  });

  it('follows a finger from «Удалить» also when it closes the row and comes back', () => {
    renderOpen();
    const button = screen.getByRole('button', { name: 'Удалить' });

    touch(button, [300, 300]).move(389, 300).move(310, 300).lift();

    expect(revealedDelete()).toBeInTheDocument();
  });

  it('stays open when a swipe right on «Удалить» is too short, and deletes nothing', () => {
    renderOpen();
    const button = screen.getByRole('button', { name: 'Удалить' });

    touch(button, [300, 300]).move(320, 300).lift();
    fireEvent.click(button);
    expect(onDelete).not.toHaveBeenCalled();

    touch(button, [300, 300]).lift();
    fireEvent.click(button);
    expect(onDelete).toHaveBeenCalledOnce();
  });

  it('follows the first finger only: a second one on it changes nothing', () => {
    render(row());

    const finger = touch(milk(), [200, 300]).move(150, 300);
    touch(milk(), [250, 300], { second: true }).move(250, 350).lift();
    finger.move(50, 300).lift();
    expect(revealedDelete()).toBeInTheDocument();

    touch(screen.getByText('Рядом'), [100, 600]).lift();
    expect(revealedDelete()).not.toBeInTheDocument();
  });

  it('settles where it is nearest when the browser takes the touch over', () => {
    render(row());

    touch(milk(), [200, 300]).move(180, 300).cancel();
    expect(revealedDelete()).not.toBeInTheDocument();
    touch(milk(), [200, 300]).move(120, 300).cancel();
    expect(revealedDelete()).toBeInTheDocument();
  });

  it('closes when it is turned off (edit mode), and stays closed', () => {
    const rerender = renderOpen();

    rerender(row(true));
    expect(revealedDelete()).not.toBeInTheDocument();
    swipe(milk(), LEFT);

    expect(revealedDelete()).not.toBeInTheDocument();
  });

  it.each<[string, readonly [number, number]]>([
    ['up', [0, -150]],
    ['down, however far left it goes then', [0, 20]],
    ['to the right, however far left it goes then', [20, 0]],
  ])('leaves alone a finger that sets out %s', (_, [dx, dy]) => {
    render(row());

    const finger = touch(milk(), [200, 300]).move(200 + dx, 300 + dy);
    finger.move(50, 300 + dy);
    expect(revealedDelete()).not.toBeInTheDocument();
    finger.lift();

    expect(revealedDelete()).not.toBeInTheDocument();
  });

  it('takes a finger only: a mouse does not move it', () => {
    render(row());

    touch(milk(), [200, 300], { pointerType: 'mouse' }).move(50, 300).lift();

    expect(revealedDelete()).not.toBeInTheDocument();
  });
});
