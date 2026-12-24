import { screen } from '@testing-library/react';

/** The message at the bottom of the screen with this text and its buttons, once it shows. */
export async function findMessage(text: string): Promise<HTMLElement> {
  const message = (await screen.findByText(text)).closest<HTMLElement>('[role="alert"]');
  if (message === null) throw new Error(`«${text}» is not in a message`);
  return message;
}
