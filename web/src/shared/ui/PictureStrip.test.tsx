import { act, fireEvent, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import '@/shared/i18n';
import { keepAway } from '@/test/nearWindow';
import { layOutStrips, scrollSlowly, scrollStrip } from '@/test/pictureStrip';
import { PictureStrip, type StripItem } from './PictureStrip';

// The pictures of a post, one at a time and moved sideways (#310). Real swiping is checked in
// Chrome by the screenshots.

const picture = (n: number, width = 300, height = 200): StripItem => ({
  src: `/picture/${String(n)}`,
  width,
  height,
});
const cover = (src: string | null): StripItem => ({
  src,
  videoHref: 'https://www.threads.com/@olga.hike/post/abc',
});
const strip = () => screen.getByRole('group', { name: 'Фотографии' });
const next = () => screen.getByRole('button', { name: 'Следующее фото' });
const previous = () => screen.getByRole('button', { name: 'Предыдущее фото' });

beforeEach(() => {
  layOutStrips();
});
afterEach(() => {
  vi.restoreAllMocks();
});

describe('PictureStrip', () => {
  it('has a video that plays in its place, with its own keys and its controls uncovered', () => {
    const player = <video data-testid="player" controls />;
    render(<PictureStrip items={[picture(1), { ...cover('/cover'), player }, picture(3)]} />);

    const place = screen.getByRole('group', { name: 'Видео 2 из 3' });
    expect(place).toContainElement(screen.getByTestId('player'));
    expect(screen.queryByRole('link')).not.toBeInTheDocument();
    expect(place.querySelector('img')).toBeNull();
    expect(screen.getByText('1/3')).toHaveClass('bottom-2');

    act(() => {
      scrollStrip(strip(), 1);
    });
    expect(screen.getByText('2/3')).toHaveClass('top-2');
    // The browser's player seeks by the arrows.
    expect(fireEvent.keyDown(screen.getByTestId('player'), { key: 'ArrowRight' })).toBe(true);
    expect(screen.getByText('2/3')).toBeInTheDocument();
    fireEvent.keyDown(strip(), { key: 'ArrowRight' });
    expect(screen.getByText('3/3')).toBeInTheDocument();
  });

  it('pauses a playing video once it is out of view', () => {
    const player = <video data-testid="player" controls />;
    render(<PictureStrip items={[{ ...cover('/cover'), player }, picture(2)]} />);
    const video = screen.getByTestId('player');
    vi.spyOn(video as HTMLVideoElement, 'paused', 'get').mockReturnValue(false);
    const pause = vi.spyOn(video as HTMLVideoElement, 'pause').mockReturnValue();

    act(() => {
      scrollStrip(strip(), 0.2);
    });
    expect(pause).not.toHaveBeenCalled();
    act(() => {
      scrollStrip(strip(), 1);
    });
    expect(pause).toHaveBeenCalledTimes(1);
  });

  it('shows every picture in order, each named by its place', () => {
    render(<PictureStrip items={[picture(1), picture(2), picture(3)]} />);

    const pictures = screen.getAllByRole('img');
    expect(pictures.map((one) => one.getAttribute('alt'))).toEqual([
      'Фото 1 из 3',
      'Фото 2 из 3',
      'Фото 3 из 3',
    ]);
    expect(pictures.map((one) => one.getAttribute('src'))).toEqual([
      '/picture/1',
      '/picture/2',
      '/picture/3',
    ]);
    expect(screen.getByText('1/3')).toBeInTheDocument();
  });

  it('counts as it is swiped, once a picture is nearer than the one before', () => {
    render(<PictureStrip items={[picture(1), picture(2), picture(3)]} />);

    act(() => {
      scrollStrip(strip(), 0.4);
    });
    expect(screen.getByText('1/3')).toBeInTheDocument();
    act(() => {
      scrollStrip(strip(), 0.6);
    });
    expect(screen.getByText('2/3')).toBeInTheDocument();
    act(() => {
      scrollStrip(strip(), 2);
    });
    expect(screen.getByText('3/3')).toBeInTheDocument();
    // VoiceOver reads the picture itself: a swipe isn't read out besides.
    expect(screen.getByRole('status')).toBeEmptyDOMElement();
  });

  it('is moved by keys from Tab, no further than its ends, and reads out where it is', async () => {
    const user = userEvent.setup();
    render(<PictureStrip items={[picture(1), picture(2), picture(3)]} />);
    await user.tab();
    expect(strip()).toHaveFocus();

    await user.keyboard('{ArrowLeft}');
    expect(screen.getByText('1/3')).toBeInTheDocument();
    await user.keyboard('{ArrowRight}');
    expect(screen.getByText('2/3')).toBeInTheDocument();
    expect(screen.getByRole('status')).toHaveTextContent('Фото 2 из 3');
    await user.keyboard('{End}{ArrowRight}');
    expect(screen.getByText('3/3')).toBeInTheDocument();
    await user.keyboard('{Home}');
    expect(screen.getByText('1/3')).toBeInTheDocument();
    expect(strip().scrollLeft).toBe(0);
  });

  it('is moved by buttons, each only where there is another picture', async () => {
    const user = userEvent.setup();
    render(<PictureStrip items={[picture(1), picture(2)]} />);
    expect(previous()).toBeDisabled();

    await user.click(next());
    expect(screen.getByText('2/2')).toBeInTheDocument();
    expect(strip().scrollLeft).toBe(400);
    expect(next()).toBeDisabled();

    await user.click(previous());
    expect(screen.getByText('1/2')).toBeInTheDocument();
  });

  it('keeps the place it goes to while it is still on its way there', async () => {
    const user = userEvent.setup();
    render(<PictureStrip items={[picture(1), picture(2), picture(3)]} />);
    scrollSlowly();

    await user.click(next());
    act(() => {
      scrollStrip(strip(), 0.2);
    });
    expect(screen.getByText('2/3')).toBeInTheDocument();
    await user.click(next());
    expect(screen.getByText('3/3')).toBeInTheDocument();
    act(() => {
      scrollStrip(strip(), 2);
    });

    // There: from now on it follows the finger again.
    act(() => {
      scrollStrip(strip(), 1);
    });
    expect(screen.getByText('2/3')).toBeInTheDocument();
  });

  it('follows a finger that stops it on its way', async () => {
    const user = userEvent.setup();
    render(<PictureStrip items={[picture(1), picture(2), picture(3)]} />);
    scrollSlowly();
    await user.keyboard('{Tab}{End}');
    expect(screen.getByText('3/3')).toBeInTheDocument();

    await user.pointer({ keys: '[TouchA>]', target: strip() });
    act(() => {
      scrollStrip(strip(), 1);
    });

    expect(screen.getByText('2/3')).toBeInTheDocument();
  });

  it('has nothing to move or count with a single picture', async () => {
    const user = userEvent.setup();
    render(<PictureStrip items={[picture(1)]} />);

    expect(screen.getByRole('img', { name: 'Фото' })).toBeInTheDocument();
    expect(screen.queryByText('1/1')).not.toBeInTheDocument();
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
    await user.tab();
    expect(document.body).toHaveFocus();
  });

  it('opens a picture by a tap, and by Enter the one that shows; a video opens only its source', async () => {
    const user = userEvent.setup();
    const onOpen = vi.fn();
    render(<PictureStrip items={[picture(1), cover('/cover'), picture(3)]} onOpen={onOpen} />);
    expect(screen.queryByRole('button', { name: /^Видео/ })).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Фото 1 из 3' }));
    expect(onOpen.mock.calls).toEqual([[0]]);
    // The focus was on the first one, which is out of sight now.
    await user.keyboard('{ArrowRight}{Enter}');
    expect(onOpen).toHaveBeenCalledTimes(1);
    await user.keyboard('{ArrowRight}{Enter}');
    expect(onOpen.mock.calls).toEqual([[0], [2]]);
  });

  it('opens a single picture from Tab', async () => {
    const user = userEvent.setup();
    const onOpen = vi.fn();
    render(<PictureStrip items={[picture(1)]} onOpen={onOpen} />);

    await user.keyboard('{Tab}{Enter}');

    expect(onOpen.mock.calls).toEqual([[0]]);
  });

  it('says why a picture isn’t there, in its place, with nothing to open', () => {
    render(
      <PictureStrip
        items={[picture(1), { src: null, message: 'Позже' }, { src: null }]}
        onOpen={vi.fn()}
      />,
    );

    expect(screen.getByRole('group', { name: 'Фото 2 из 3' })).toHaveTextContent('Позже');
    expect(screen.queryByRole('button', { name: 'Фото 2 из 3' })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Фото 3 из 3' })).toBeEmptyDOMElement();
  });

  it('names what is about to be seen, once it is near the window', () => {
    const comeNear = keepAway();
    const onNear = vi.fn<(place: number) => void>();
    const near = () => [...new Set(onNear.mock.calls.flat())];
    render(<PictureStrip items={[1, 2, 3, 4, 5].map((n) => picture(n))} onNear={onNear} />);
    expect(near()).toEqual([]);

    comeNear();
    expect(near()).toEqual([0, 1]);
    act(() => {
      scrollStrip(strip(), 2);
    });
    expect(near()).toEqual([0, 1, 2, 3]);
  });

  it('has room for its tallest picture before any is loaded', () => {
    render(<PictureStrip items={[picture(1, 300, 200), picture(2, 200, 400), cover(null)]} />);

    expect(strip()).toHaveStyle({ aspectRatio: '0.5' });
  });

  it('opens a video at its source, with its cover or without', () => {
    render(<PictureStrip items={[picture(1), cover('/cover'), cover(null)]} />);

    const video = screen.getByRole('link', { name: 'Видео 2 из 3, откроется в источнике' });
    expect(video).toHaveAttribute('href', 'https://www.threads.com/@olga.hike/post/abc');
    expect(video).toHaveAttribute('target', '_blank');
    expect(video.querySelector('img')).toHaveAttribute('src', '/cover');
    const bare = screen.getByRole('link', { name: 'Видео 3 из 3, откроется в источнике' });
    expect(bare.querySelector('img')).toBeNull();
    fireEvent.click(next());
    expect(screen.getByRole('status')).toHaveTextContent('Видео 2 из 3, откроется в источнике');
  });
});
