import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { isAfter } from '@/test/dom';
import { ArticleRow } from './ArticleRow';
import { GroupedSection } from './GroupedSection';

// An article as one row (#319): its parts in order, headings as headings, a caption by its picture.

describe('ArticleRow', () => {
  it('has the parts in order, each as what it is, in one row', () => {
    render(
      <GroupedSection label="Статья">
        <ArticleRow
          parts={[
            { text: 'Рама', heading: true },
            { text: 'Лёгкая.\nС запасом: https://velo.example/rama' },
            { text: 'Синяя рама', picture: <span>фото</span> },
            { text: '', picture: <span>другое</span> },
          ]}
        />
      </GroupedSection>,
    );

    const heading = screen.getByRole('heading', { level: 2, name: 'Рама' });
    const paragraph = screen.getByText(/Лёгкая\.\s+С запасом/);
    const picture = screen.getByText('фото');
    const caption = screen.getByText('Синяя рама');
    const order = [heading, paragraph, picture, caption, screen.getByText('другое')];
    order.slice(1).forEach((part, i) => {
      expect(isAfter(part, order[i] as HTMLElement)).toBe(true);
    });
    expect(screen.getByRole('link', { name: 'https://velo.example/rama' })).toBeInTheDocument();
    expect(new Set(order.map((part) => part.closest('.col-span-full'))).size).toBe(1);
    expect(document.querySelectorAll('p')).toHaveLength(2);
  });
});
