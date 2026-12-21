import { ASSISTANTS_SECTION } from '@/features/assistants';

export { SettingsPage } from './SettingsPage';

/** Path of the Settings screen, for links from other screens. */
export const SETTINGS_PATH = '/settings';

/** Settings scrolled to «Ассистенты», for «Подключить ассистента» (#197). */
export const SETTINGS_ASSISTANTS_PATH = `${SETTINGS_PATH}#${ASSISTANTS_SECTION}`;
