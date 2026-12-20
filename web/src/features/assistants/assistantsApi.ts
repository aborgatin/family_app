import { api } from '@/shared/api';

/** An Assistant's code as the server sends it (GLOSSARY "Assistant"). */
export type Assistant = 'CLAUDE' | 'CHATGPT' | 'INSPECTOR';

/** The client asking for a connection: its Assistant, and whether it runs on this computer. */
export interface ConsentClient {
  assistant: Assistant;
  loopback: boolean;
}

export function fetchConsentClient(clientId: string): Promise<ConsentClient> {
  return api.get<ConsentClient>(`/api/assistants/clients/${encodeURIComponent(clientId)}`);
}
