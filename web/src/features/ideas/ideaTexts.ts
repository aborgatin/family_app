import type { TFunction } from 'i18next';
import { dayOf, daysFromToday, shortDay } from '@/shared/dates';
import type { FamilyMember } from '@/features/members';
import type { Idea } from './useIdeas';

/** «сегодня», «вчера», «3 дня назад» within a week, else «12 нояб.». */
export function ideaDay(t: TFunction, at: string, now: Date): string {
  const when = new Date(at);
  const days = -daysFromToday(dayOf(when), now);
  if (days <= 0) return t('ideas.today');
  if (days === 1) return t('ideas.yesterday');
  if (days < 7) return t('ideas.daysAgo', { count: days });
  return shortDay(when, now);
}

/**
 * «Анна · вчера»: the author's name and the day the Idea was made; a deleted Member's Ideas keep
 * their name. Just the day while the author is not on this device yet.
 */
export function ideaByline(
  t: TFunction,
  idea: Idea,
  members: ReadonlyMap<string, FamilyMember> | undefined,
  now: Date,
): string {
  const day = ideaDay(t, idea.createdAt, now);
  const author = members?.get(idea.authorId);
  return author === undefined ? day : t('ideas.byline', { name: author.displayName, day });
}
