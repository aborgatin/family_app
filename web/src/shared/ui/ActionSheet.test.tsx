import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { expect, it, vi } from 'vitest';
import '@/shared/i18n';
import { ConfirmRow } from './ConfirmRow';

it('gives the focus back to the row that asked', async () => {
  const user = userEvent.setup();
  render(
    <ConfirmRow title="Выйти" confirm={{ title: 'Выйти?', action: 'Выйти' }} onConfirm={vi.fn()} />,
  );

  await user.click(screen.getByRole('button', { name: 'Выйти' }));
  await user.click(screen.getByRole('button', { name: 'Отменить' }));

  await waitFor(() => {
    expect(screen.getByRole('button', { name: 'Выйти' })).toHaveFocus();
  });
});
