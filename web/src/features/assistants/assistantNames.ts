import type { Assistant } from './assistantsApi';

/**
 * Each Assistant's names in the app: its own, its program on the Member's computer (a loopback
 * client), and the site a web client's request comes from.
 */
export const ASSISTANT_TEXTS = {
  CLAUDE: { name: 'assistants.claude', program: 'assistants.claudeCode', origin: 'claude.ai' },
  CHATGPT: { name: 'assistants.chatGpt', program: 'assistants.codex', origin: 'chatgpt.com' },
  INSPECTOR: { name: 'assistants.inspector', program: 'assistants.inspector', origin: 'claude.ai' },
} as const satisfies Record<Assistant, { name: string; program: string; origin: string }>;
