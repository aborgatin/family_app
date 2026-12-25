import { screen, waitFor, type BoundFunctions, type queries } from '@testing-library/react';
import type { UserEvent } from '@testing-library/user-event';
import { expect } from 'vitest';

/** Waits until no sheet and no question is open. */
export async function sheetClosed(): Promise<void> {
  await waitFor(() => {
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });
}

/** Presses the button `name` of the open sheet (`within` its dialog). */
export async function press(
  user: UserEvent,
  sheet: BoundFunctions<typeof queries>,
  name: string,
): Promise<void> {
  await user.click(sheet.getByRole('button', { name }));
}
