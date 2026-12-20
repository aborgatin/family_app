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

/** A connected Assistant and its last call to `/mcp` (`null` before its first). */
export interface Connection {
  assistant: Assistant;
  lastCall: string | null;
}

/** Settings «Ассистенты» (online only, S4 exception): the MCP address and the connections. */
export interface AssistantsOverview {
  address: string;
  connections: Connection[];
}

export function fetchAssistants(): Promise<AssistantsOverview> {
  return api.get<AssistantsOverview>('/api/assistants');
}

/** «Отключить»: ends this Member's Assistant connection on all their devices. Idempotent. */
export function disconnectAssistant(assistant: Assistant): Promise<void> {
  return api.delete<undefined>(`/api/assistants/connections/${assistant}`);
}
