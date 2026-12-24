import { describe, expect, it } from 'vitest';
import pageTexts from '@/shared/cases/pageTexts.json';
import { descriptionLine } from './descriptionLine';

// How a row's line goes on after the title (#279). The server's `PageTextsTest` makes the titles and
// descriptions of the same cases. The posts, pages and accounts are made up.

describe('A row’s description line', () => {
  it.each(pageTexts.cases)('after $name', ({ title, description, line }) => {
    expect(descriptionLine(title, description)).toBe(line);
  });

  it.each([
    ['a text without the title’s words', 'Пирог…', 'Кухня: Сырники\nТворог'],
    ['a text that has them only inside a line', 'творог…', 'Кухня: Сырники\nЕщё творог и мука'],
    ['a title of no words', '…', 'Кухня: Сырники'],
    ['no title', null, 'Кухня: Сырники'],
  ])('is whole for %s', (_, title, description) => {
    expect(descriptionLine(title, description)).toBe(description);
  });
});
