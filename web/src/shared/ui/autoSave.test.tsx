import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiError, NETWORK_UNAVAILABLE } from '@/shared/api';
import '@/shared/i18n';
import { autoSaveMessages, useAutoSaveText } from './autoSave';
import { GroupedSection } from './GroupedSection';
import { InputRow } from './InputRow';

// The text field every auto-saved screen uses, when the saved value changes under it.

const save = vi.fn<(value: string) => Promise<string>>();

function NameRow({ saved }: { saved: string }) {
  const { input, failure } = useAutoSaveText({ name: 'name', saved, save });
  return (
    <GroupedSection messages={autoSaveMessages([failure])}>
      <InputRow label="Название" {...input} />
    </GroupedSection>
  );
}

/** The row with `saved`; `arrives` is a pull that brings another value. */
function renderRow(saved: string) {
  const { rerender } = render(<NameRow saved={saved} />);
  return {
    user: userEvent.setup(),
    field: screen.getByRole('textbox', { name: 'Название' }),
    arrives: (value: string) => {
      rerender(<NameRow saved={value} />);
    },
  };
}

beforeEach(() => {
  save.mockReset().mockImplementation((value) => Promise.resolve(value));
});

describe('useAutoSaveText', () => {
  it('shows a value that arrives before anything is typed, so typing starts from it', async () => {
    const { user, field, arrives } = renderRow('Хлеб');
    await user.click(field);

    arrives('Хлеб ржаной');
    expect(field).toHaveValue('Хлеб ржаной');

    await user.type(field, '!');
    await user.tab();
    expect(save.mock.calls).toEqual([['Хлеб ржаной!']]);
  });

  it('left untouched saves nothing, also when a value arrived meanwhile', async () => {
    const { user, field, arrives } = renderRow('Хлеб');
    await user.click(field);
    arrives('Молоко');
    await user.tab();

    expect(field).toHaveValue('Молоко');
    expect(save).not.toHaveBeenCalled();
  });

  it('keeps what is typed when a value arrives, and saves it', async () => {
    const { user, field, arrives } = renderRow('Хлеб');
    await user.type(field, ' белый');

    arrives('Молоко');
    expect(field).toHaveValue('Хлеб белый');

    await user.tab();
    expect(save.mock.calls).toEqual([['Хлеб белый']]);
    expect(field).toHaveValue('Хлеб белый');
  });

  it('typed back to what it was, saves nothing over the value that arrived, and shows it', async () => {
    const { user, field, arrives } = renderRow('Хлеб');
    await user.type(field, '!');
    arrives('Молоко');
    await user.type(field, '{Backspace}');
    await user.tab();

    expect(field).toHaveValue('Молоко');
    expect(save).not.toHaveBeenCalled();
  });

  it('follows the saved value again once it is the same as the typed one', async () => {
    const { user, field, arrives } = renderRow('Хлеб');
    await user.clear(field);
    await user.type(field, 'Молоко');
    arrives('Молоко');
    arrives('Кефир');

    expect(field).toHaveValue('Кефир');
  });

  it('saves going back to the earlier text while another one is being saved', async () => {
    let finish: (value: string) => void = () => undefined;
    save.mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          finish = resolve;
        }),
    );
    const { user, field } = renderRow('Хлеб');
    await user.type(field, '!{Enter}{Backspace}');
    await user.tab();
    finish('Хлеб!');

    expect(save.mock.calls).toEqual([['Хлеб!'], ['Хлеб']]);
    expect(field).toHaveValue('Хлеб');
  });

  it('keeps the typed text and says so when the save fails, also when a value arrives', async () => {
    save.mockRejectedValueOnce(new ApiError(0, NETWORK_UNAVAILABLE));
    const { user, field, arrives } = renderRow('Хлеб');
    await user.type(field, '!');
    await user.tab();
    const retry = await screen.findByRole('button', { name: 'Повторить' });

    arrives('Молоко');
    expect(field).toHaveValue('Хлеб!');
    expect(field).toBeInvalid();

    await user.click(retry);
    await waitFor(() => {
      expect(field).toBeValid();
    });
    expect(save.mock.calls).toEqual([['Хлеб!'], ['Хлеб!']]);
    expect(field).toHaveValue('Хлеб!');
  });
});
