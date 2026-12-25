import { screen, within } from '@testing-library/react';
import type { UserEvent } from '@testing-library/user-event';

/**
 * The entries of the open List menu («⋯» or a List's row), top to bottom, once the Pins are read
 * (with the Pin entry).
 */
export async function listMenuEntries(): Promise<(string | null)[]> {
  await screen.findByRole('menuitem', { name: /главной/ });
  return screen.getAllByRole('menuitem').map((entry) => entry.textContent);
}

/** Answers «Удалить» to the question on show: of the List menu, or of a Link's «⋯». */
export async function confirmDelete(user: UserEvent): Promise<void> {
  await user.click(
    within(await screen.findByRole('dialog')).getByRole('button', { name: 'Удалить' }),
  );
}
