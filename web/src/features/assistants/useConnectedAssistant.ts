import { useTranslation } from 'react-i18next';
import { useLoad } from '@/shared/load';
import { ASSISTANT_TEXTS } from './assistantTexts';
import { fetchAssistants } from './assistantsApi';

/**
 * The name of an Assistant the signed-in Member has connected («Claude»), the first of their
 * connections; `null` with none; `undefined` while it is not known: loading, or offline (Settings
 * «Ассистенты» is online only, S4 exception).
 */
export function useConnectedAssistant(): string | null | undefined {
  const { t } = useTranslation();
  const { load } = useLoad(fetchAssistants);
  if (load.status !== 'ready') return undefined;
  const [first] = load.value.connections;
  return first === undefined ? null : t(ASSISTANT_TEXTS[first.assistant].name);
}
