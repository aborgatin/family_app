import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useSearchParams } from 'react-router';
import { ApiError, errorMessageKey } from '@/shared/api';
import { postPage } from '@/shared/browser';
import { useLoad } from '@/shared/load';
import { Button, CenteredPage, EmptyState, GroupedSection, SwitchRow } from '@/shared/ui';
import { useSession } from '@/features/auth';
import { ASSISTANT_TEXTS } from './assistantTexts';
import { type ConsentClient, fetchConsentClient } from './assistantsApi';

export const CONSENT_PATH = '/oauth/consent';

/** Where the Member's answer goes: the authorization server, which redirects to the Assistant. */
const AUTHORIZE = '/oauth2/authorize';

const NOT_FOUND = 'assistant_client.not_found';

/** The «Чтение» and «Запись» rows' `name`s, which the group's footer refers to. */
const READ_ROW = 'medicalRead';
const WRITE_ROW = 'medicalWrite';

/** The scope of reading Medical cards, granted only with «Медкарты» «Чтение» on. */
const MEDICAL = 'medical';

/** The scope of writing Medical cards, granted only with «Чтение» and «Запись» on (ticket #179). */
const MEDICAL_WRITE = 'medical_write';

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

/**
 * The consent screen of an Assistant connection (`/oauth/consent`, spec #167 "UI and Copy"): the
 * authorization server sends the Member here with the asking client, its scopes and a state. The
 * screen names the Assistant (from the redirect table, via the server) and where the request comes
 * from. When the Assistant asks for `medical`, the group «Медкарты» has the switch «Чтение», off by
 * default, whose footer says another adult's card stays hidden from the Assistant; when it asks for
 * `medical_write` too, the switch «Запись» below it, off and disabled while «Чтение» is off (turning
 * «Чтение» off turns it off). «Разрешить» posts the requested scopes back to the authorization
 * server, `medical` only with «Чтение» on, `medical_write` only with both on;
 * «Отмена» none, which the Assistant receives as a refusal. Both leave the app as a full page load.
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
  const [medicalRead, setMedicalRead] = useState(false);
  const [medicalWrite, setMedicalWrite] = useState(false);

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
  const assistantName = t(ASSISTANT_TEXTS[assistant].name);
  const asksMedical = request.scopes.includes(MEDICAL);
  const asksMedicalWrite = asksMedical && request.scopes.includes(MEDICAL_WRITE);
  const granted = request.scopes.filter(
    (scope) =>
      (scope !== MEDICAL || medicalRead) &&
      (scope !== MEDICAL_WRITE || (asksMedical && medicalRead && medicalWrite)),
  );
  const answer = (scopes: readonly string[]) => {
    postPage(AUTHORIZE, {
      client_id: request.clientId,
      state: request.state,
      ...(scopes.length > 0 && { scope: scopes }),
    });
  };

  return (
    <CenteredPage
      title={t('assistants.consent.title', { assistant: assistantName })}
      intro={
        loopback
          ? t('assistants.consent.signedInOnThisComputer', {
              name,
              program: t(ASSISTANT_TEXTS[assistant].program),
            })
          : t('assistants.consent.signedInFrom', {
              name,
              origin: ASSISTANT_TEXTS[assistant].origin,
            })
      }
    >
      <GroupedSection
        label={t('assistants.consent.title', { assistant: assistantName })}
        messages={[{ text: t('assistants.consent.body', { assistant: assistantName }) }]}
      />
      {asksMedical && (
        <GroupedSection
          header={t('assistants.consent.medical.title')}
          messages={[
            {
              text: t('assistants.consent.medical.readAbout', { assistant: assistantName }),
              row: READ_ROW,
            },
            asksMedicalWrite && {
              text: t('assistants.consent.medical.writeAbout', { assistant: assistantName }),
              row: WRITE_ROW,
            },
          ]}
        >
          <SwitchRow
            label={t('assistants.consent.medical.read')}
            name={READ_ROW}
            value={medicalRead}
            onChange={(read) => {
              setMedicalRead(read);
              if (!read) setMedicalWrite(false);
            }}
          />
          {asksMedicalWrite && (
            <SwitchRow
              label={t('assistants.consent.medical.write')}
              name={WRITE_ROW}
              value={medicalWrite}
              onChange={setMedicalWrite}
              disabled={!medicalRead}
            />
          )}
        </GroupedSection>
      )}
      <Button
        variant="primary"
        onClick={() => {
          answer(granted);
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
