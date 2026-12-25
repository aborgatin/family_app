import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { GroupedSection } from './GroupedSection';
import { TextRow } from './TextRow';

// What stands under the text of a row, as one row with it (#310).

describe('TextRow', () => {
  it('has what is below under its text, and alone without a text', () => {
    const { container } = render(
      <GroupedSection>
        <TextRow text="Пластыри" below={<span>фото</span>} />
        <TextRow text="" below={<span>другое</span>} />
      </GroupedSection>,
    );

    const text = screen.getByText('Пластыри');
    const below = screen.getByText('фото');
    expect(text.compareDocumentPosition(below) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(screen.getByText('другое')).toBeInTheDocument();
    expect(container.querySelectorAll('p')).toHaveLength(1);
  });
});
