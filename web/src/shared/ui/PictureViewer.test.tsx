import { act, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import '@/shared/i18n';
import { layOutStrips, scrollStrip } from '@/test/pictureStrip';
import { PictureViewer } from './PictureViewer';

// Pictures full screen, from one to the next (#311). Swiping and zooming for real are checked in
// Chrome by the screenshots, and on an iPhone by hand.

const pictures = (count: number) =>
  Array.from({ length: count }, (_, i) => ({ src: `/picture/${String(i + 1)}` }));

function open(count: number, start = 0) {
  const onClose = vi.fn();
  const view = render(<PictureViewer items={pictures(count)} start={start} onClose={onClose} />);
  return { ...view, onClose };
}
const viewer = () => screen.getByRole('dialog');
const pages = () => within(viewer()).getByRole('group', { name: 'Фотографии' });

beforeEach(() => {
  layOutStrips();
});
afterEach(() => {
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

describe('PictureViewer', () => {
  it('opens at a picture, and VoiceOver reads which one of how many', () => {
    open(4, 2);

    expect(viewer()).toHaveAccessibleName('Фото 3 из 4');
    expect(viewer()).toHaveFocus();
    expect(pages().scrollLeft).toBe(800);
    expect(screen.getByText('3/4')).toBeInTheDocument();
    expect(
      within(viewer())
        .getAllByRole('img')
        .map((one) => one.getAttribute('alt')),
    ).toEqual(['Фото 1 из 4', 'Фото 2 из 4', 'Фото 3 из 4', 'Фото 4 из 4']);
  });

  it('goes on by swiping, keys and buttons, no further than its ends', async () => {
    const user = userEvent.setup();
    open(3);

    act(() => {
      scrollStrip(pages(), 1);
    });
    expect(viewer()).toHaveAccessibleName('Фото 2 из 3');
    await user.keyboard('{ArrowRight}{ArrowRight}');
    expect(viewer()).toHaveAccessibleName('Фото 3 из 3');
    expect(screen.getByRole('status')).toHaveTextContent('Фото 3 из 3');
    expect(screen.getByRole('button', { name: 'Следующее фото' })).toBeDisabled();
    await user.click(screen.getByRole('button', { name: 'Предыдущее фото' }));
    expect(viewer()).toHaveAccessibleName('Фото 2 из 3');
    await user.keyboard('{Home}');
    expect(pages().scrollLeft).toBe(0);
  });

  it('names what is about to be seen, from where it opens', () => {
    const onNear = vi.fn<(place: number) => void>();
    render(<PictureViewer items={pictures(6)} start={3} onNear={onNear} onClose={vi.fn()} />);
    const near = () => [...new Set(onNear.mock.calls.flat())];
    expect(near()).toEqual([2, 3, 4]);

    act(() => {
      scrollStrip(pages(), 4);
    });

    expect(near()).toEqual([2, 3, 4, 5]);
  });

  it('says why a picture isn’t there, in its place', () => {
    render(
      <PictureViewer
        items={[...pictures(1), { src: null, message: 'Позже' }]}
        start={1}
        onClose={vi.fn()}
      />,
    );

    expect(within(viewer()).getByRole('group', { name: 'Фото 2 из 2' })).toHaveTextContent('Позже');
  });

  it('is left by «Назад» and by Esc', async () => {
    const user = userEvent.setup();
    const { onClose, unmount } = open(2);
    await user.click(screen.getByRole('button', { name: 'Назад' }));
    expect(onClose).toHaveBeenCalledTimes(1);
    unmount();

    const again = open(2);
    await user.keyboard('{Escape}');
    expect(again.onClose).toHaveBeenCalledTimes(1);
  });

  it('has nothing to move or count with a single picture', () => {
    open(1);

    expect(viewer()).toHaveAccessibleName('Фото');
    expect(screen.queryByText('1/1')).not.toBeInTheDocument();
    expect(screen.getAllByRole('button')).toEqual([screen.getByRole('button', { name: 'Назад' })]);
  });

  it('leaves the finger to a zoomed picture: no swiping on until it is whole again', async () => {
    const viewport = Object.assign(new EventTarget(), { scale: 1 });
    vi.stubGlobal('visualViewport', viewport);
    open(2);
    expect(pages()).toHaveClass('overflow-x-auto');
    const zoom = (scale: number) => {
      act(() => {
        viewport.scale = scale;
        viewport.dispatchEvent(new Event('resize'));
      });
    };

    zoom(2);
    expect(pages()).toHaveClass('overflow-x-hidden');
    zoom(1);
    await waitFor(() => {
      expect(pages()).toHaveClass('overflow-x-auto');
    });
  });

  it('keeps what is under it from scrolling, while it is open', () => {
    const { unmount } = open(2);
    expect(document.documentElement).toHaveStyle({ overflow: 'hidden' });

    unmount();

    expect(document.documentElement).not.toHaveStyle({ overflow: 'hidden' });
  });
});
