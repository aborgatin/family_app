import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { ListRow } from './ListRow';

// The colours themselves are checked in both themes by theme.test.ts.

describe("A ListRow's value", () => {
  it('is grey without a tone', () => {
    render(<ListRow title="Плавание" value="5 уроков" />);
    expect(screen.getByText('5 уроков')).toHaveClass('text-secondary-label');
  });

  it('is orange for attention and red for danger, instead of grey', () => {
    render(
      <>
        <ListRow title="Плавание" value="0 уроков" valueTone="attention" />
        <ListRow title="Рисование" value="долг 1" valueTone="danger" />
      </>,
    );
    const orange = screen.getByText('0 уроков');
    expect(orange).toHaveClass('text-attention');
    expect(orange).not.toHaveClass('text-secondary-label');
    const red = screen.getByText('долг 1');
    expect(red).toHaveClass('text-destructive');
    expect(red).not.toHaveClass('text-secondary-label');
  });
});

// Where a line ends is the browser's: the class is what a test can see of it.
describe("A ListRow's title", () => {
  const title = 'Подготовка к олимпиаде по математике';

  it('is cut at the end of the first line', () => {
    render(<ListRow title={title} />);
    expect(screen.getByText(title)).toHaveClass('truncate');
  });

  it('is cut at the end of the second line with twoLines, whole for VoiceOver', () => {
    render(<ListRow title={title} wrapTitle="twoLines" />);
    expect(screen.getByText(title)).toHaveClass('line-clamp-2');
    expect(screen.getByText(title)).not.toHaveClass('truncate');
  });

  it('is never cut with wrapTitle', () => {
    render(<ListRow title={title} wrapTitle />);
    expect(screen.getByText(title)).not.toHaveClass('truncate');
    expect(screen.getByText(title)).not.toHaveClass('line-clamp-2');
  });
});
