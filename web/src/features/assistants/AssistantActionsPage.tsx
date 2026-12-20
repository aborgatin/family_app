import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { asApiError, errorMessage, type ErrorMessage } from '@/shared/api';
import { useLoad } from '@/shared/load';
import {
  EmptyState,
  GroupedSection,
  ListRow,
  LoadingRow,
  Page,
  useFooterLines,
  type SectionMessage,
} from '@/shared/ui';
import { ASSISTANT_TEXTS } from './assistantNames';
import { type AssistantAction, fetchActions } from './assistantsApi';
import { useMomentText } from './useMomentText';

/** Path of «Действия ассистентов», opened from Settings «Ассистенты». */
export const ACTIONS_PATH = '/settings/assistants/actions';

interface AssistantActionsPageProps {
  /** Path of Settings, where the screen goes back to. */
  settingsPath: string;
}

/**
 * «Действия ассистентов» (spec #167 "Assistant actions log"; ticket #174), online only like the
 * rest of Settings «Ассистенты»: what the Member's Assistants changed, newest first, one row each
 * («сегодня, 18:20 · Claude · Добавил 12 товаров в «Mercadona», 2 пропустил»), opening the screen
 * of what it changed. 50 rows at a time, «Показать ещё» for the next 50.
 */
export function AssistantActionsPage({ settingsPath }: AssistantActionsPageProps) {
  const { t } = useTranslation();
  const lines = useFooterLines();
  const atText = useMomentText('assistants.actions.at');
  const { load, retry, update } = useLoad(() => fetchActions(0));
  const [pages, setPages] = useState(1);
  const [loadingMore, setLoadingMore] = useState(false);
  const [moreError, setMoreError] = useState<ErrorMessage>();

  async function showMore() {
    setLoadingMore(true);
    setMoreError(undefined);
    try {
      const next = await fetchActions(pages);
      update((loaded) => ({ actions: [...loaded.actions, ...next.actions], more: next.more }));
      setPages(pages + 1);
    } catch (failure: unknown) {
      setMoreError(errorMessage(asApiError(failure)));
    } finally {
      setLoadingMore(false);
    }
  }

  const messages: (SectionMessage | false)[] = [
    load.status === 'failed' && lines.failure(errorMessage(load.error), retry),
    lines.failure(moreError),
  ];
  const empty = load.status === 'ready' && load.value.actions.length === 0;

  return (
    <Page
      title={t('assistants.actions.title')}
      back={{ to: settingsPath, title: t('settings.title') }}
    >
      {empty ? (
        <EmptyState>{t('assistants.actions.empty')}</EmptyState>
      ) : (
        <GroupedSection messages={messages}>
          {load.status === 'loading' && <LoadingRow />}
          {load.status === 'ready' && (
            <>
              {load.value.actions.map((action: AssistantAction) => (
                <ListRow
                  key={action.id}
                  title={t('assistants.actions.row', {
                    at: atText(action.at),
                    assistant: t(ASSISTANT_TEXTS[action.assistant].name),
                    summary: action.summary,
                  })}
                  wrapTitle
                  to={appPath(action.url)}
                />
              ))}
              {load.value.more && (
                <ListRow
                  title={t('assistants.actions.more')}
                  accent
                  busy={loadingMore}
                  disabled={loadingMore}
                  onClick={() => {
                    void showMore();
                  }}
                />
              )}
            </>
          )}
        </GroupedSection>
      )}
    </Page>
  );
}

/** The app's own path of a screen the server names by its full URL (on the Assistants' origin). */
function appPath(url: string): string {
  const { pathname, search, hash } = new URL(url, window.location.origin);
  return pathname + search + hash;
}
