import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { anna, invitesHandler, masha, membersHandler, sessionHandler } from '@/test/fixtures';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { syncServer } from '@/test/syncServer';

type Six = [HTMLElement, HTMLElement, HTMLElement, HTMLElement, HTMLElement, HTMLElement];

/** «Разделы»: its six tiles, in order. */
async function tiles() {
  const section = await screen.findByRole('region', { name: 'Разделы' });
  const list = within(section).getByRole('list', { name: 'Разделы' });
  return within(list).getAllByRole('listitem') as Six;
}

describe('Home', () => {
  it('shows the large title «Семья», then «Дети», «Разделы» and «Закреплённые», and no module rows', async () => {
    server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
    syncServer.seed('child', [masha]);

    renderApp('/');

    expect(await screen.findByRole('heading', { level: 1, name: 'Семья' })).toBeInTheDocument();
    await screen.findByRole('region', { name: 'Дети' });
    await screen.findByRole('region', { name: 'Закреплённые' });
    expect(
      screen.getAllByRole('heading', { level: 2 }).map((header) => header.textContent),
    ).toEqual(['Дети', 'Разделы', 'Закреплённые']);
    for (const row of ['Медкарта', 'Цели и сферы', 'Идеи']) {
      expect(screen.queryByRole('region', { name: row })).not.toBeInTheDocument();
    }
  });

  it('has a tile per module in «Разделы», the live ones opening their screens, then the upcoming ones «скоро»', async () => {
    server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
    const user = userEvent.setup();

    const app = renderApp('/');

    const items = await tiles();
    expect(items.map((item) => item.textContent)).toEqual([
      'Медкарта',
      'Цели',
      'Идеи',
      'Ссылкискоро',
      'Рецептыскоро',
      'Поездкискоро',
    ]);
    await user.click(within(items[0]).getByRole('link', { name: 'Медкарта' }));
    expect(app.location()).toBe('/medical');
    await app.router.navigate('/');
    await user.click(within((await tiles())[2]).getByRole('link', { name: 'Идеи' }));
    expect(app.location()).toBe('/ideas');
  });

  it('shows what a greyed tile will be in a toast on its tap', async () => {
    server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
    const user = userEvent.setup();

    const app = renderApp('/');

    const items = await tiles();
    await user.click(within(items[3]).getByRole('button', { name: 'Ссылки, скоро' }));
    expect(screen.getByRole('alert')).toHaveTextContent(
      'Скоро: ссылки, которые хочется сохранить, в одном месте',
    );
    await user.click(within(items[4]).getByRole('button', { name: 'Рецепты, скоро' }));
    expect(screen.getByRole('alert')).toHaveTextContent(
      'Скоро: рецепты и кнопка „ингредиенты в покупки“',
    );
    await user.click(within(items[5]).getByRole('button', { name: 'Поездки, скоро' }));
    expect(screen.getByRole('alert')).toHaveTextContent('Скоро: поездки со списком вещей в дорогу');
    expect(app.location()).toBe('/');

    await user.click(within(screen.getByRole('alert')).getByRole('button', { name: 'Закрыть' }));
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('opens Settings with the gear button in the nav bar', async () => {
    server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
    server.use(membersHandler([anna]), invitesHandler([]));
    const user = userEvent.setup();

    const app = renderApp('/');
    const navBar = await screen.findByRole('banner');
    await user.click(within(navBar).getByRole('link', { name: 'Настройки' }));

    expect(app.location()).toBe('/settings');
  });
});
