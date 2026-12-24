import { describe, expect, it } from 'vitest';
import { descriptionLine } from './descriptionLine';

// How a row's line goes on after the title (#279), for each shape of a page's description the
// server makes (`PageTexts`). The posts, pages and accounts are made up.

describe('A row’s description line', () => {
  it.each([
    [
      'a page title that was cut',
      'Зелёный шарф за один вечер: схема, пряжа, спицы и…',
      'Зелёный шарф за один вечер: схема, пряжа, спицы и советы для начинающих',
      'советы для начинающих',
    ],
    [
      'a post’s other lines',
      'Сырники за 15 минут…',
      'Кухня Пример: Сырники за 15 минут\nТворог, яйцо, мука\n\nЖарить на среднем огне',
      'Творог, яйцо, мука\n\nЖарить на среднем огне',
    ],
    [
      'the rest of a long first line',
      'Сырники на завтрак…',
      'Кухня Пример: Сырники на завтрак с вареньем\nТворог',
      'с вареньем\nТворог',
    ],
    ['punctuation dropped before «…»', 'Сырники…', 'Кухня: Сырники — это просто', 'это просто'],
    ['dots after the title', 'Сырники…', 'Кухня: Сырники...\n.\n.\nТворог', 'Творог'],
    ['a bar after the title', 'Сырники…', 'Сырники | Кухня', 'Кухня'],
    ['a closing quote', 'Пирог «Осень…', 'Кухня: Пирог «Осень», с яблоками', 'с яблоками'],
    ['a quoted word next', 'Сырники…', 'Кухня: Сырники: «Те самые»', '«Те самые»'],
    ['a straight quote next', 'Сырники…', 'Кухня: Сырники, "те самые"', '"те самые"'],
    ['a bracket next', 'Сырники…', 'Кухня: Сырники (без муки)', '(без муки)'],
    ['a mention next', 'Спасибо…', 'Кухня: Спасибо, @primer', '@primer'],
    ['an emoji next', 'Сырники…', 'Кухня: Сырники 🥞 и чай', '🥞 и чай'],
    ['lines of emoji before the title', 'Сырники…', 'Кухня: ✨✨\n\n🥞\nСырники\nТворог', 'Творог'],
    ['a colon in the account', 'Сырники…', 'Дом: кухня: Сырники\nТворог', 'Творог'],
    ['a colon in the title', 'Рецепт: сырники…', 'Кухня: Рецепт: сырники\nТворог', 'Творог'],
    ['an account that starts as the title', 'Сырники…', 'Сырники дома: Сырники\nТворог', 'Творог'],
    ['an account that has the title’s start', 'Сыр…', 'Дом: Сырная: Сыр\nТворог', 'Творог'],
    [
      'a long word cut inside',
      'Оченьдлинноесло…',
      'Кухня: Оченьдлинноеслово, а потом другие',
      'а потом другие',
    ],
    ['a long word cut at its hyphen', 'https://example.com/a…', 'https://example.com/a-b c', 'c'],
  ])('goes on after %s', (_, title, description, line) => {
    expect(descriptionLine(title, description)).toBe(line);
  });

  it.each([
    ['only the title', 'Сырники', 'Кухня: ✨\nСырники'],
    ['a title with its own dots', 'Ждём…', 'Кухня: ✨\nЖдём…'],
    ['only signs', 'Сырники…', 'Кухня: Сырники!\n...'],
    ['only the end of a cut word', 'Оченьдлинноесло…', 'Оченьдлинноеслово'],
  ])('is none after %s', (_, title, description) => {
    expect(descriptionLine(title, description)).toBeNull();
  });

  it.each([
    ['the account alone', 'Сырники', 'Автор: Кухня Пример'],
    ['an account that starts as the title', 'Кухня', 'Автор: Кухня Пример'],
    ['an account named as the title', 'Кухня', 'Автор: Кухня'],
    ['the account of a post that is one word', 'Автор', 'Автор: Кухня'],
    ['an account under a title with its own dots', 'Кухня…', 'Автор: Кухня Пример'],
    ['a text without the title’s words', 'Пирог…', 'Кухня: Сырники\nТворог'],
    ['a text that has them only inside a line', 'творог…', 'Кухня: Сырники\nЕщё творог и мука'],
    ['a title of no words', '…', 'Кухня: Сырники'],
    ['no title', null, 'Кухня: Сырники'],
  ])('is whole for %s', (_, title, description) => {
    expect(descriptionLine(title, description)).toBe(description);
  });
});
