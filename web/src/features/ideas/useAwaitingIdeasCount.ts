import { useSession } from '@/features/auth';
import { awaitedQuestion, discussionsByIdea, useIdeaComments } from './useIdeaComments';
import { useIdeas } from './useIdeas';

/**
 * How many of this Member's own Ideas await their answer (a Question to the author with nothing
 * from them after it): the count on Home's «Идеи» tile (spec #208). 0 until both are read.
 */
export function useAwaitingIdeasCount(): number {
  const memberId = useSession().session.member?.id;
  const ideas = useIdeas().load;
  const comments = useIdeaComments().load;
  if (memberId === undefined || ideas.status !== 'ready' || comments.status !== 'ready') return 0;
  const discussions = discussionsByIdea(comments.value);
  return ideas.value.filter(
    (idea) =>
      idea.authorId === memberId &&
      awaitedQuestion(idea, discussions.get(idea.id) ?? []) !== undefined,
  ).length;
}
