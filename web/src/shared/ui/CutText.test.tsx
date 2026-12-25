import { act, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { layOutLines } from '@/test/textLines';
import { CutText } from './CutText';
import { GroupedSection } from './GroupedSection';

// A text cut after a number of lines, with the way to the whole of it (#308).

const lines = (n: number) =>
  Array.from({ length: n }, (_, i) => `Строка ${String(i + 1)}`).join('\n');

function show(text: string, more: { always?: boolean } = {}) {
  render(
    <MemoryRouter>
      <GroupedSection>
        <CutText text={text} lines={8} more={{ label: 'Читать полностью', to: '/all', ...more }} />
      </GroupedSection>
    </MemoryRouter>,
  );
}
const more = () => screen.queryByRole('link', { name: 'Читать полностью' });

afterEach(() => {
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

describe('CutText', () => {
  it('shows a text that fits whole, and nothing more', () => {
    layOutLines(40);
    show(lines(8));

    expect(screen.getByText(/Строка 8/)).toBeInTheDocument();
    expect(more()).not.toBeInTheDocument();
  });

  it('leads to the whole of a longer one', () => {
    layOutLines(40);
    show(lines(9));

    expect(more()).toHaveAttribute('href', '/all');
  });

  it('leads there from a text that fits too, when there is more than it', () => {
    layOutLines(40);
    show('Коротко', { always: true });

    expect(more()).toBeInTheDocument();
  });

  it('finds out again when the width changes', () => {
    const page = layOutLines(40);
    show('а'.repeat(300));
    expect(more()).not.toBeInTheDocument();

    act(() => {
      page.resize(20);
    });
    expect(more()).toBeInTheDocument();

    act(() => {
      page.resize(40);
    });
    expect(more()).not.toBeInTheDocument();
  });

  it('shows markup as text, and an address as a link', () => {
    show('<b>Раз</b> https://example.com/a');

    expect(screen.getByText(/<b>Раз<\/b>/)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'https://example.com/a' })).toBeInTheDocument();
  });
});
