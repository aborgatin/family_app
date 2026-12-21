import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { anna, invitesHandler, membersHandler, sessionHandler } from '@/test/fixtures';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';

describe('Home', () => {
  it('shows the large title «Семья» and the Lists', async () => {
    server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);

    renderApp('/');

    expect(await screen.findByRole('heading', { level: 1, name: 'Семья' })).toBeInTheDocument();
    // A section per List kind, in this order.
    await screen.findByRole('button', { name: 'Добавить список покупок' });
    expect(
      screen.getAllByRole('heading', { level: 2 }).map((header) => header.textContent),
    ).toEqual(['Покупки', 'Дела', 'Желания']);
  });

  it('calls the todo List kind «Дела»: its section, «Добавить …» and «Новый …»', async () => {
    server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
    const user = userEvent.setup();

    renderApp('/');

    const todo = await screen.findByRole('region', { name: 'Дела' });
    await user.click(await within(todo).findByRole('button', { name: 'Добавить список дел' }));
    expect(screen.getByRole('dialog', { name: 'Новый список дел' })).toBeInTheDocument();
    expect(document.body).not.toHaveTextContent('TODO');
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
