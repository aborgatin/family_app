import { expect, it } from 'vitest';
import { compareNames } from '.';

it('compareNames sorts «ё» with «е», not after «я»', () => {
  expect(['Яна', 'Жанна', 'Ёлка', 'Егор'].sort(compareNames)).toEqual([
    'Егор',
    'Ёлка',
    'Жанна',
    'Яна',
  ]);
});
