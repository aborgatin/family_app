import { expect, it } from 'vitest';
import cases from '@/shared/cases/ingredientNames.json';
import { usuallyAtHomeId } from './useUsuallyAtHome';

// The server gives a name's row the same id (`UsuallyAtHomeSyncTest`): it refuses any other.
it.each(cases.usuallyAtHomeId)('gives «$ingredient» the id the server does', (c) => {
  expect(usuallyAtHomeId(c.ingredient)).toBe(c.id);
});
