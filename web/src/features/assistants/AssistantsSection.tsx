import { useEffect, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { asApiError, errorMessage, type ErrorMessage } from '@/shared/api';
import { dayAndTime } from '@/shared/dates';
import { useLoad } from '@/shared/load';
import {
  ActionSheet,
  Button,
  GroupedSection,
  ListRow,
  LoadingRow,
  useFooterLines,
  type SectionMessage,
} from '@/shared/ui';
import { ACTIONS_PATH } from './AssistantActionsPage';
import { ASSISTANT_TEXTS } from './assistantTexts';
import {
  type Assistant,
  type Connection,
  disconnectAssistant,
  fetchAssistants,
} from './assistantsApi';

/** The section's `id`: Settings scrolled to it is `/settings#assistants`. */
export const ASSISTANTS_SECTION = 'assistants';

/** How long the footer says «Адрес скопирован». */
const COPIED_MS = 3000;

type Copy = 'idle' | 'copied' | 'failed';

/**
 * Settings «Ассистенты» (spec #167, ticket #172), online only (S4 exception, like the Goals
 * switch): the address to add as a connector with «Скопировать», then one row per connected
 * Assistant (every client of it together) with its last call. Tapping a row asks, then
 * «Отключить» ends that Assistant's access on all the Member's devices. Once the Member's
 * Assistant actions log has a row, «Действия ассистентов ›» opens it (ticket #174).
 */
export function AssistantsSection() {
  const { t } = useTranslation();
  const lines = useFooterLines();
  const { load, retry, update } = useLoad(fetchAssistants);
  const [asking, setAsking] = useState<Assistant>();
  const [disconnecting, setDisconnecting] = useState<Assistant>();
  const [error, setError] = useState<ErrorMessage>();
  const [copy, setCopy] = useState<Copy>('idle');

  useEffect(() => {
    if (copy !== 'copied') return;
    const timer = setTimeout(() => {
      setCopy('idle');
    }, COPIED_MS);
    return () => {
      clearTimeout(timer);
    };
  }, [copy]);

  async function copyAddress(address: string) {
    setCopy('idle');
    try {
      await navigator.clipboard.writeText(address);
      setCopy('copied');
    } catch {
      setCopy('failed');
    }
  }

  async function disconnect(assistant: Assistant) {
    setDisconnecting(assistant);
    setError(undefined);
    try {
      await disconnectAssistant(assistant);
      update((overview) => ({
        ...overview,
        connections: overview.connections.filter(
          (connection) => connection.assistant !== assistant,
        ),
      }));
    } catch (failure: unknown) {
      setError(errorMessage(asApiError(failure)));
    } finally {
      setDisconnecting(undefined);
    }
  }

  const messages: (SectionMessage | false)[] = [
    load.status === 'failed' && lines.failure(errorMessage(load.error), retry),
    lines.failure(error),
    copy === 'failed' && { text: t('assistants.settings.copyFailed'), tone: 'error' },
    copy === 'copied' && { text: t('assistants.settings.copied'), announce: true },
    load.status === 'ready' && { text: t('assistants.settings.about') },
  ];
  const asked = asking === undefined ? undefined : t(ASSISTANT_TEXTS[asking].name);

  return (
    <GroupedSection
      id={ASSISTANTS_SECTION}
      header={t('assistants.settings.title')}
      messages={messages}
    >
      {load.status === 'loading' && <LoadingRow />}
      {load.status === 'ready' && (
        <>
          <ListRow
            title={t('assistants.settings.address')}
            subtitle={load.value.address}
            wrapSubtitle
            value={
              <Button
                onClick={() => {
                  void copyAddress(load.value.address);
                }}
              >
                {t('assistants.settings.copy')}
              </Button>
            }
          />
          {load.value.connections.map((connection: Connection) => (
            <ListRow
              key={connection.assistant}
              title={t(ASSISTANT_TEXTS[connection.assistant].name)}
              {...(connection.medical.includes('read') && {
                subtitle: connection.medical.includes('write')
                  ? t('assistants.settings.medicalReadWrite')
                  : t('assistants.settings.medicalRead'),
              })}
              {...(connection.lastCall !== null && {
                value: t(
                  'assistants.settings.lastCall',
                  dayAndTime(t, new Date(connection.lastCall), new Date()),
                ),
              })}
              busy={disconnecting === connection.assistant}
              disabled={disconnecting !== undefined}
              onClick={() => {
                setAsking(connection.assistant);
              }}
            />
          ))}
          {load.value.hasActions && (
            <ListRow title={t('assistants.actions.title')} to={ACTIONS_PATH} />
          )}
        </>
      )}
      <ActionSheet
        open={asking !== undefined}
        onOpenChange={(open) => {
          if (!open) setAsking(undefined);
        }}
        title={t('assistants.settings.disconnect.title', { assistant: asked })}
        message={t('assistants.settings.disconnect.message', { assistant: asked })}
        actions={[
          {
            label: t('assistants.settings.disconnect.action'),
            destructive: true,
            onSelect: () => {
              if (asking !== undefined) void disconnect(asking);
            },
          },
        ]}
      />
    </GroupedSection>
  );
}
