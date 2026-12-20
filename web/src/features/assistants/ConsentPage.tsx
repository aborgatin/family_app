import { useTranslation } from 'react-i18next';
import { useSearchParams } from 'react-router';
import { ApiError, errorMessageKey } from '@/shared/api';
import { postPage } from '@/shared/browser';
import { useLoad } from '@/shared/load';
import { Button, CenteredPage, EmptyState, GroupedSection } from '@/shared/ui';
import { useSession } from '@/features/auth';
import { type Assistant, type ConsentClient, fetchConsentClient } from './assistantsApi';

export const CONSENT_PATH = '/oauth/consent';

/** Where the Member's answer goes: the authorization server, which redirects to the Assistant. */
const AUTHORIZE = '/oauth2/authorize';

const NOT_FOUND = 'assistant_client.not_found';

/** The authorization server's redirect to this screen: the client, its scopes, a server state. */
interface ConsentRequest {
  clientId: string;
  state: string;
  scopes: string[];
}

function consentRequest(search: URLSearchParams): ConsentRequest | undefined {
  const clientId = search.get('client_id');
  const state = search.get('state');
  if (clientId === null || clientId === '' || state === null || state === '') return undefined;
  const scopes = (search.get('scope') ?? '').split(' ').filter((scope) => scope !== '');
  return { clientId, state, scopes };
}

function useAssistantTexts() {
  const { t } = useTranslation();
  return {
    name: (assistant: Assistant) =>
      assistant === 'CLAUDE'
        ? t('assistants.claude')
        : assistant === 'CHATGPT'
          ? t('assistants.chatGpt')
          : t('assistants.inspector'),
    /** The Assistant's program on the Member's computer (a loopback client). */
    program: (assistant: Assistant) =>
      assistant === 'CLAUDE'
        ? t('assistants.claudeCode')
        : assistant === 'CHATGPT'
          ? t('assistants.codex')
          : t('assistants.inspector'),
    /** The site a web client's request comes from. */
    origin: (assistant: Assistant) => (assistant === 'CHATGPT' ? 'chatgpt.com' : 'claude.ai'),
  };
}

/**
 * The consent screen of an Assistant connection (`/oauth/consent`, spec #167 "UI and Copy"): the
 * authorization server sends the Member here with the asking client, its scopes and a state. The
 * screen names the Assistant (from the redirect table, via the server) and where the request comes
 * from; «Разрешить» posts every requested scope back to the authorization server, «Отмена» none,
 * which the Assistant receives as a refusal. Both leave the app as a full page load.
 */
export function ConsentPage() {
  const { t } = useTranslation();
  const [search] = useSearchParams();
  const request = consentRequest(search);
  const clientId = request?.clientId ?? '';
  const { load, retry } = useLoad<ConsentClient>(
    () =>
      request === undefined
        ? Promise.reject(new ApiError(404, NOT_FOUND))
        : fetchConsentClient(clientId),
    clientId,
  );
  const { session } = useSession();
  const texts = useAssistantTexts();

  if (load.status !== 'ready' || request === undefined) {
    const failed = load.status === 'failed';
    return (
      <CenteredPage title={t('assistants.consent.titleUnknown')}>
        {failed ? (
          <EmptyState
            compact
            role="alert"
            action={
              load.error.code === NOT_FOUND ? undefined : (
                <Button onClick={retry}>{t('common.retry')}</Button>
              )
            }
          >
            {t(errorMessageKey(load.error.code))}
          </EmptyState>
        ) : (
          <EmptyState compact role="status">
            {t('common.loading')}
          </EmptyState>
        )}
      </CenteredPage>
    );
  }

  const { assistant, loopback } = load.value;
  const name = session.member?.displayName ?? '';
  const answer = (scopes: readonly string[]) => {
    postPage(AUTHORIZE, {
      client_id: request.clientId,
      state: request.state,
      ...(scopes.length > 0 && { scope: scopes }),
    });
  };

  return (
    <CenteredPage
      title={t('assistants.consent.title', { assistant: texts.name(assistant) })}
      intro={
        loopback
          ? t('assistants.consent.signedInOnThisComputer', {
              name,
              program: texts.program(assistant),
            })
          : t('assistants.consent.signedInFrom', { name, origin: texts.origin(assistant) })
      }
    >
      <GroupedSection
        label={t('assistants.consent.title', { assistant: texts.name(assistant) })}
        messages={[{ text: t('assistants.consent.body', { assistant: texts.name(assistant) }) }]}
      />
      <Button
        variant="primary"
        onClick={() => {
          answer(request.scopes);
        }}
      >
        {t('assistants.consent.allow')}
      </Button>
      <Button
        onClick={() => {
          answer([]);
        }}
      >
        {t('assistants.consent.cancel')}
      </Button>
    </CenteredPage>
  );
}
