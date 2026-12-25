import { fireEvent, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { fakeTime } from '@/test/fakeTime';
import { swipe, touch } from '@/test/swipe';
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
const deleteButton = () => screen.queryByRole('button', { name: 'Удалить' });

describe('SwipeToDelete', () => {
  beforeEach(() => {
    onDelete.mockClear();
    onTap.mockClear();
  });

  function renderOpen() {
    const { rerender } = render(row());
    swipe(milk(), { by: [-150, 0] });
    expect(deleteButton()).toBeInTheDocument();
    return rerender;
  }

  it('reveals «Удалить» on a swipe left, and deletes only on a tap on it', () => {
    renderOpen();
    expect(onDelete).not.toHaveBeenCalled();

    fireEvent.click(screen.getByRole('button', { name: 'Удалить' }));

    expect(onDelete).toHaveBeenCalledOnce();
    expect(deleteButton()).not.toBeInTheDocument();
  });

  it('closes on a tap on the row, which does nothing else; the next tap is the row’s', () => {
    renderOpen();

    touch(milk(), [100, 300]).lift();
    fireEvent.click(milk());
    expect(deleteButton()).not.toBeInTheDocument();
    expect(onTap).not.toHaveBeenCalled();

    touch(milk(), [100, 300]).lift();
    fireEvent.click(milk());
    expect(onTap).toHaveBeenCalledOnce();
  });

  it('closes on a touch elsewhere', () => {
    renderOpen();

    touch(screen.getByText('Рядом'), [100, 600]).lift();

    expect(deleteButton()).not.toBeInTheDocument();
  });

  it('closes on a swipe right', () => {
    renderOpen();

    swipe(milk());

    expect(deleteButton()).not.toBeInTheDocument();
  });

  it('closes when it is turned off (edit mode), and stays closed', () => {
    const rerender = renderOpen();

    rerender(row(true));
    expect(deleteButton()).not.toBeInTheDocument();
    swipe(milk(), { by: [-150, 0] });

    expect(deleteButton()).not.toBeInTheDocument();
  });

  it.each<[string, readonly [number, number]]>([
    ['up', [0, -150]],
    ['down, however far left it goes then', [0, 20]],
    ['to the right, however far left it goes then', [20, 0]],
  ])('leaves alone a finger that sets out %s', (_, [dx, dy]) => {
    render(row());

    const finger = touch(milk(), [200, 300]).move(200 + dx, 300 + dy);
    finger.move(50, 300 + dy);
    expect(deleteButton()).not.toBeInTheDocument();
    finger.lift();

    expect(deleteButton()).not.toBeInTheDocument();
  });

  it('takes a finger only: a mouse does not move it', () => {
    render(row());

    touch(milk(), [200, 300], { pointerType: 'mouse' }).move(50, 300).lift();

    expect(deleteButton()).not.toBeInTheDocument();
  });
});
