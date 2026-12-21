import { useState } from 'react';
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
  useCopy,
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
  const { copy, message: copyMessage } = useCopy({
    copied: t('assistants.settings.copied'),
    failed: t('assistants.settings.copyFailed'),
  });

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
    copyMessage ?? false,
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
            wrapSubtitle="anywhere"
            value={
              <Button
                onClick={() => {
                  void copy(load.value.address);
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
