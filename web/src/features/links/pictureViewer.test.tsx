import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { openedFrom } from '@/shared/ui';
import { anna, sessionHandler } from '@/test/fixtures';
import {
  folderRow,
  keptPage,
  keptPicture,
  linkRow,
  seedKeptPage,
  type KeptPostSeed,
} from '@/test/links';
import { layOutStrips, scrollStrip } from '@/test/pictureStrip';
import { picturesIn, postPicturesServer } from '@/test/postPictures';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { announceChanges, syncServer } from '@/test/syncServer';
import { layOutLines } from '@/test/textLines';

// A post's picture full screen (spec #305, ticket #311), opened from the Link's screen and from the
// reading screen. The viewer itself: shared/ui/PictureViewer.test.tsx.

const cinema = folderRow(1, 'Кино');
const post = linkRow(1, cinema.id, 'https://www.threads.com/@anna.kino/post/abc', {
  pageTitle: 'Зимние мультфильмы',
});
const LINK = `/links/${post.id}`;

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  syncServer.seed('folder', [cinema]);
  layOutLines(40);
  layOutStrips();
  postPicturesServer();
});
afterEach(() => {
  vi.restoreAllMocks();
});

function seedKept(...posts: KeptPostSeed[]) {
  seedKeptPage(post, 'anna.kino', posts);
}
const picture = (name: string) => screen.findByRole('button', { name });
const viewer = (name: string) => screen.findByRole('dialog', { name });
const strip = () => screen.getByRole('group', { name: 'Фотографии' });
const noViewer = () =>
  waitFor(() => {
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

describe('A post’s picture', () => {
  it('opens full screen where it was tapped, and back returns to the same place', async () => {
    seedKept({ text: 'Раз', media: ['p1', 'p2', 'p3', 'p4'].map((id) => keptPicture(id)) });
    const user = userEvent.setup();
    const app = renderApp(LINK);
    await picture('Фото 1 из 4');
    act(() => {
      scrollStrip(strip(), 1);
    });

    await user.click(await picture('Фото 2 из 4'));

    const open = await viewer('Фото 2 из 4');
    await waitFor(async () => {
      expect(await picturesIn(open)).toEqual(['p1', 'p2', 'p3']);
    });
    await user.click(within(open).getByRole('button', { name: 'Назад' }));
    await noViewer();
    expect(app.location()).toBe(LINK);
    expect(screen.getByText('2/4')).toBeInTheDocument();
    expect(await picture('Фото 2 из 4')).toHaveFocus();
  });

  it('leaves the screen under it as it was: its way back still leads to where it was opened from', async () => {
    seedKept({ text: 'Раз', media: [keptPicture('a')] });
    const user = userEvent.setup();
    const app = renderApp('/links');
    await act(() =>
      app.router.navigate(LINK, { state: openedFrom({ to: '/links?q=снег', title: 'Поиск' }) }),
    );

    await user.click(await picture('Фото'));

    await viewer('Фото');
    expect(screen.getByRole('link', { name: 'Поиск', hidden: true })).toBeInTheDocument();
  });

  it('is left by the browser’s back, on the reading screen too', async () => {
    seedKept(
      { text: 'Раз', media: [keptPicture('a')] },
      { text: 'Два', media: [keptPicture('b'), keptPicture('c')] },
    );
    const user = userEvent.setup();
    const app = renderApp(`${LINK}/read`);

    await user.click(await picture('Фото 2 из 2'));

    const open = await viewer('Фото 2 из 2');
    await waitFor(async () => {
      expect(await picturesIn(open)).toEqual(['b', 'c']);
    });
    await act(() => app.router.navigate(-1));
    await noViewer();
    expect(app.location()).toBe(`${LINK}/read`);
    expect(screen.getByText('Два')).toBeInTheDocument();
  });

  it('closed twice in a row goes back only once', async () => {
    seedKept({ text: 'Раз', media: [keptPicture('a')] });
    const user = userEvent.setup();
    const app = renderApp('/links');
    await act(() => app.router.navigate(LINK));
    await user.click(await picture('Фото'));
    const back = within(await viewer('Фото')).getByRole('button', { name: 'Назад' });

    act(() => {
      back.click();
      back.click();
    });

    await noViewer();
    expect(app.location()).toBe(LINK);
  });

  describe.each([
    ['the Link’s screen', LINK],
    ['the reading screen', `${LINK}/read`],
  ])('that goes while it is open, on %s', (_, screenPath) => {
    async function openedOverFolders() {
      seedKept({ text: 'Раз', media: [keptPicture('a')] }, 'Два');
      const user = userEvent.setup();
      const app = renderApp('/links');
      await act(() => app.router.navigate(screenPath));
      await user.click(await picture('Фото'));
      await viewer('Фото');
      return app;
    }
    /** The browser's next back leaves the screen itself. */
    async function expectOneBackToFolders(app: Awaited<ReturnType<typeof openedOverFolders>>) {
      await noViewer();
      await waitFor(() => {
        expect(app.router.state.location.state).toBeNull();
      });
      expect(app.location()).toBe(screenPath);
      await act(() => app.router.navigate(-1));
      expect(app.location()).toBe('/links');
    }

    it('takes its step in the history with it, as the post is got again', async () => {
      const app = await openedOverFolders();

      seedKept({ text: 'Раз', media: [keptPicture('b')] }, 'Два');
      await announceChanges();

      await expectOneBackToFolders(app);
    });

    it('does so as the post is deleted', async () => {
      const app = await openedOverFolders();

      syncServer.change('kept_page', keptPage(post, '', []).page.id, 'deleted');
      syncServer.change('link', post.id, { keptPosts: null, keptPictures: null });
      await announceChanges();

      await expectOneBackToFolders(app);
    });

    it('does so as the Link is deleted', async () => {
      const app = await openedOverFolders();

      syncServer.change('link', post.id, 'deleted');
      await announceChanges();

      await expectOneBackToFolders(app);
    });

    it('takes no second step when the Member is closing it just then', async () => {
      const app = await openedOverFolders();
      // A step back takes a moment in a browser: this one is on its way all the time.
      const step = vi.spyOn(app.router, 'navigate').mockResolvedValue();
      act(() => {
        screen.getByRole('button', { name: 'Назад' }).click();
      });

      seedKept({ text: 'Новый', media: [keptPicture('b')] });
      await announceChanges();

      await screen.findByText('Новый');
      expect(step.mock.calls).toEqual([[-1]]);
    });

    it('is left again when the browser’s forward leads to it', async () => {
      const app = await openedOverFolders();
      seedKept({ text: 'Раз', media: [keptPicture('b')] }, 'Два');
      await announceChanges();
      await noViewer();
      await waitFor(() => {
        expect(app.router.state.location.state).toBeNull();
      });

      await act(() => app.router.navigate(1));

      await expectOneBackToFolders(app);
    });

    it('is waited for while the post isn’t here yet, and stays when only the rest of it changes', async () => {
      seedKept({ text: 'Раз', media: [keptPicture('a')] }, 'Два');
      const release = syncServer.holdPulls();
      const app = renderApp('/links');
      const state = { openPicture: 'a' }; // As after a reload.
      await act(() => app.router.navigate(screenPath, { state }));
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument();

      release();

      await viewer('Фото');
      syncServer.change('link', post.id, { keptIncomplete: true });
      await announceChanges();
      expect(await screen.findByText('Сохранено не полностью')).toBeInTheDocument();
      expect(await viewer('Фото')).toBeInTheDocument();
      expect(app.router.state.location.state).toEqual(state);
    });
  });

  it('is counted among the pictures: a video has no place full screen, and doesn’t open it', async () => {
    seedKept({
      text: 'Раз',
      media: [keptPicture('p1'), keptPicture('cover', { kind: 'VIDEO' }), keptPicture('p2')],
    });
    const user = userEvent.setup();
    renderApp(LINK);
    await screen.findByRole('link', { name: /^Видео 2 из 3/ });
    expect(screen.queryByRole('button', { name: /^Видео/ })).not.toBeInTheDocument();

    await user.click(await picture('Фото 3 из 3'));

    const open = await viewer('Фото 2 из 2');
    await waitFor(async () => {
      expect(await picturesIn(open)).toEqual(['p1', 'p2']);
    });
  });

  it('not seen yet says so full screen too, without a connection', async () => {
    seedKept({ text: 'Раз', media: ['p1', 'p2', 'p3', 'p4'].map((id) => keptPicture(id)) });
    const user = userEvent.setup();
    const app = renderApp(LINK);
    await waitFor(async () => {
      expect(await picturesIn(strip())).toEqual(['p1', 'p2']);
    });
    app.unmount();
    renderApp(LINK, { offline: true });
    await user.click(await picture('Фото 1 из 4'));
    await viewer('Фото 1 из 4');

    await user.keyboard('{ArrowRight}{ArrowRight}');

    const open = await viewer('Фото 3 из 4');
    expect(await within(open).findByRole('group', { name: 'Фото 3 из 4' })).toHaveTextContent(
      'Фото появится, когда будет интернет',
    );
  });
});
