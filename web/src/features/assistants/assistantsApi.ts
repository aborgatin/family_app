import { api } from '@/shared/api';

/** An Assistant's code as the server sends it (GLOSSARY "Assistant"). */
export type Assistant = 'CLAUDE' | 'CHATGPT' | 'INSPECTOR';

/**
 * The client asking for a connection: its Assistant, whether it runs on this computer, and the
 * other Members by name, whose Medical cards it won't see.
 */
export interface ConsentClient {
  assistant: Assistant;
  loopback: boolean;
  otherMembers: string[];
}

/** A Medical permission of a connection: `read` with the `medical` scope (ticket #178). */
export type MedicalPermission = 'read';

export function fetchConsentClient(clientId: string): Promise<ConsentClient> {
  return api.get<ConsentClient>(`/api/assistants/clients/${encodeURIComponent(clientId)}`);
}

/**
 * A connected Assistant, its last call to `/mcp` (`null` before its first), and its Medical
 * permissions over all its authorizations.
 */
export interface Connection {
  assistant: Assistant;
  lastCall: string | null;
  medical: MedicalPermission[];
}

/**
 * Settings «Ассистенты» (online only, S4 exception): the MCP address, the connections, and whether
 * the Member's Assistant actions log has a row.
 */
export interface AssistantsOverview {
  address: string;
  connections: Connection[];
  hasActions: boolean;
}

export function fetchAssistants(): Promise<AssistantsOverview> {
  return api.get<AssistantsOverview>('/api/assistants');
}

/** «Отключить»: ends this Member's Assistant connection on all their devices. Idempotent. */
export function disconnectAssistant(assistant: Assistant): Promise<void> {
  return api.delete<undefined>(`/api/assistants/connections/${assistant}`);
}

/**
 * One row of the Assistant actions log: who, when, which tool, the server's Russian sentence of
 * what it did («Добавил 12 товаров в «Mercadona», 2 пропустил»), and the app screen it changed.
 */
export interface AssistantAction {
  id: string;
  assistant: Assistant;
  at: string;
  tool: string;
  summary: string;
  url: string;
}

/** A page of the log, newest first, and whether another follows. */
export interface ActionsPage {
  actions: AssistantAction[];
  more: boolean;
}

/** The Member's own Assistant actions log, 50 rows from page `page` (from 0). Online only. */
export function fetchActions(page: number): Promise<ActionsPage> {
  return api.get<ActionsPage>(`/api/assistants/actions?page=${String(page)}`);
}
