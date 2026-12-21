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
  Page,
  Sections,
  useCopy,
  useFooterLines,
} from '@/shared/ui';
import { ACTIONS_PATH } from './assistantsPaths';
import { ASSISTANT_TEXTS } from './assistantTexts';
import {
  type Assistant,
  type Connection,
  disconnectAssistant,
  fetchAssistants,
} from './assistantsApi';

interface AssistantsPageProps {
  /** Path of Settings, where the screen goes back to. */
  settingsPath: string;
}

/**
 * Settings «Ассистенты» (spec #167, ticket #172; its own screen since #223), online only (S4
 * exception): a group of the connected Assistants (every client of one together) with their last
 * call, then «Действия ассистентов ›» once the Member's Assistant actions log has a row (#174);
 * then «Подключить ещё» («Подключить» with none connected): the address to add as a connector,
 * with «Скопировать». Tapping an Assistant asks, then «Отключить» ends its access on all the
 * Member's devices.
 */
export function AssistantsPage({ settingsPath }: AssistantsPageProps) {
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

  const asked = asking === undefined ? undefined : t(ASSISTANT_TEXTS[asking].name);

  return (
    <Page
      title={t('assistants.settings.title')}
      back={{ to: settingsPath, title: t('settings.title') }}
    >
      <Sections>
        {load.status === 'loading' && (
          <GroupedSection>
            <LoadingRow />
          </GroupedSection>
        )}
        {load.status === 'failed' && (
          <GroupedSection messages={[lines.failure(errorMessage(load.error), retry)]} />
        )}
        {load.status === 'ready' && (
          <>
            {(load.value.connections.length > 0 || load.value.hasActions) && (
              <GroupedSection
                label={t('assistants.settings.title')}
                messages={[lines.failure(error)]}
              >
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
              </GroupedSection>
            )}
            <GroupedSection
              header={
                load.value.connections.length > 0
                  ? t('assistants.settings.connectMore')
                  : t('assistants.settings.connect')
              }
              messages={[copyMessage ?? false, { text: t('assistants.settings.about') }]}
            >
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
            </GroupedSection>
          </>
        )}
      </Sections>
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
    </Page>
  );
}

/**
 * The connected Assistants' names for the «Ассистенты» row of Settings («Claude, ChatGPT»), in the
 * screen's order; `undefined` with none connected, while loading and when they can't be loaded.
 */
export function useConnectedAssistantNames(): string | undefined {
  const { t } = useTranslation();
  const { load } = useLoad(fetchAssistants);
  if (load.status !== 'ready' || load.value.connections.length === 0) return undefined;
  return load.value.connections
    .map((connection) => t(ASSISTANT_TEXTS[connection.assistant].name))
    .join(', ');
}
