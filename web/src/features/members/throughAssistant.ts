import type { TFunction } from 'i18next';

/**
 * Who wrote something: the Member's name, «Анна через Claude» when they did it through the Assistant
 * `via` (`null`: on their own device).
 */
export function throughAssistant(
  t: TFunction,
  name: string,
  via: string | null | undefined,
): string {
  return via == null ? name : t('common.through', { name, assistant: via });
}
