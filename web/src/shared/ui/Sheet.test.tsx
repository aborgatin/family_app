import { render, screen, within } from '@testing-library/react';
import { expect, it, vi } from 'vitest';
import { GroupedSection } from './GroupedSection';
import { InputRow } from './InputRow';
import { Sheet } from './Sheet';

it('opens without focus in a field, so a phone’s keyboard stays closed', () => {
  render(
    <Sheet open onOpenChange={vi.fn()} title="Новый рецепт" onDone={vi.fn()}>
      <GroupedSection>
        <InputRow label="Название" name="name" value="" onChange={vi.fn()} />
      </GroupedSection>
    </Sheet>,
  );

  const sheet = screen.getByRole('dialog', { name: 'Новый рецепт' });
  expect(sheet).toHaveFocus();
  expect(within(sheet).getByRole('textbox', { name: 'Название' })).not.toHaveFocus();
});
