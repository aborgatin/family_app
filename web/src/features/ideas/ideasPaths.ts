import { generatePath } from 'react-router';

/** The Ideas «Идеи», from Home. */
export const IDEAS_PATH = '/ideas';

/** The route of an Idea's own screen. */
export const IDEA_PATH = '/ideas/:ideaId';

/** The screen of the Idea `ideaId`. */
export function ideaPath(ideaId: string): string {
  return generatePath(IDEA_PATH, { ideaId });
}
