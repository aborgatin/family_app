import type { TFunction } from 'i18next';
import { dayOf, daysFromToday, shortDay, timeOf } from '@/shared/dates';
import type { FamilyMember } from '@/features/members';
import type { IdeaComment } from './useIdeaComments';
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

/**
 * «Анна · вчера · 2 комментария»: `ideaByline`, then how many comments its Discussion has (nothing
 * when none).
 */
export function ideaRowByline(
  t: TFunction,
  idea: Idea,
  members: ReadonlyMap<string, FamilyMember> | undefined,
  comments: number,
  now: Date,
): string {
  const byline = ideaByline(t, idea, members, now);
  return comments === 0 ? byline : t('ideas.withComments', { byline, count: comments });
}

/**
 * «Анна · сегодня 10:12»: the writer's name and when; «вчера 18:40», else «12 нояб. 09:05». Just
 * the time while the writer is not on this device yet.
 */
export function commentByline(
  t: TFunction,
  comment: IdeaComment,
  members: ReadonlyMap<string, FamilyMember> | undefined,
  now: Date,
): string {
  const at = new Date(comment.createdAt);
  const days = -daysFromToday(dayOf(at), now);
  const day = days <= 0 ? t('ideas.today') : days === 1 ? t('ideas.yesterday') : shortDay(at, now);
  const when = t('ideas.commentTime', { day, time: timeOf(at) });
  const writer = members?.get(comment.authorId);
  return writer === undefined ? when : t('ideas.byline', { name: writer.displayName, day: when });
}
