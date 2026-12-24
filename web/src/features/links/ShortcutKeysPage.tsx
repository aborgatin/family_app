import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { asApiError, errorMessage, failureMessages, type ErrorMessage } from '@/shared/api';
import { dayAndTime } from '@/shared/dates';
import { useLoad } from '@/shared/load';
import {
  Button,
  EditableRow,
  GroupedSection,
  InputRow,
  ListRow,
  LoadingRow,
  Page,
  Sections,
  Sheet,
  useCopy,
  useFooterLines,
} from '@/shared/ui';
import {
  createShortcutKey,
  fetchShortcutKeys,
  revokeShortcutKey,
  type NewShortcutKey,
  type ShortcutKey,
} from './shortcutKeysApi';

interface ShortcutKeysPageProps {
  /** Path of Settings, where the screen goes back to. */
  settingsPath: string;
}

/**
 * Settings «Команда «В Семью»» (spec #235, ticket #266), online only (S4 exception): the Member's
 * Shortcut keys, one per phone, each with when it was created and last used; a tap asks, then
 * «Отозвать» stops it at once. «Новый ключ» asks for the phone's name; the key it makes shows above
 * the list with «Скопировать» until the screen is left, and never again.
 */
export function ShortcutKeysPage({ settingsPath }: ShortcutKeysPageProps) {
  const { t } = useTranslation();
  const lines = useFooterLines();
  const { load, retry, update } = useLoad(fetchShortcutKeys);
  const [created, setCreated] = useState<NewShortcutKey>();
  const [naming, setNaming] = useState(false);
  const [revoking, setRevoking] = useState<string>();
  const [error, setError] = useState<ErrorMessage>();
  const { copy, message: copyMessage } = useCopy({
    copied: t('links.shortcut.copied'),
    failed: t('links.shortcut.copyFailed'),
  });

  async function revoke(id: string) {
    setRevoking(id);
    setError(undefined);
    try {
      await revokeShortcutKey(id);
      update((keys) => keys.filter((key) => key.id !== id));
      setCreated((shown) => (shown?.id === id ? undefined : shown));
    } catch (failure: unknown) {
      setError(errorMessage(asApiError(failure)));
    } finally {
      setRevoking(undefined);
    }
  }

  function about({ createdAt, lastUsedAt }: ShortcutKey): string {
    // In the middle of a sentence, so «сегодня», not «Сегодня».
    const moment = (at: string) => {
      const { day, time } = dayAndTime(t, new Date(at), new Date());
      return { day: day.toLowerCase(), time };
    };
    const day = moment(createdAt).day;
    return lastUsedAt === null
      ? t('links.shortcut.neverUsed', { created: day })
      : t('links.shortcut.used', { created: day, ...moment(lastUsedAt) });
  }

  return (
    <Page title={t('links.shortcut.title')} back={{ to: settingsPath, title: t('settings.title') }}>
      <Sections>
        {load.status === 'loading' && (
          <GroupedSection>
            <LoadingRow />
          </GroupedSection>
        )}
        {load.status === 'failed' && (
          <GroupedSection messages={[lines.failure(errorMessage(load.error), retry)]} />
        )}
        {created !== undefined && (
          <GroupedSection
            header={t('links.shortcut.newTitle')}
            messages={[copyMessage ?? false, { text: t('links.shortcut.onlyNow') }]}
          >
            <ListRow
              title={created.name}
              subtitle={created.key}
              wrapSubtitle="anywhere"
              value={
                <Button
                  onClick={() => {
                    void copy(created.key);
                  }}
                >
                  {t('links.shortcut.copy')}
                </Button>
              }
            />
          </GroupedSection>
        )}
        {load.status === 'ready' && (
          <GroupedSection
            header={t('links.shortcut.keys')}
            messages={[lines.failure(error), { text: t('links.shortcut.about') }]}
          >
            {load.value.map((key) => (
              <EditableRow
                key={key.id}
                title={key.name}
                subtitle={about(key)}
                wrapSubtitle="words"
                busy={revoking === key.id}
                confirm={{
                  title: t('links.shortcut.confirmRevoke', { name: key.name }),
                  message: t('links.shortcut.confirmRevokeMessage'),
                  action: t('links.shortcut.revoke'),
                }}
                askOnTap
                onDelete={() => {
                  void revoke(key.id);
                }}
              />
            ))}
            <ListRow
              accent
              title={t('links.shortcut.newTitle')}
              onClick={() => {
                setNaming(true);
              }}
            />
          </GroupedSection>
        )}
      </Sections>
      {naming && (
        <NewKeySheet
          onCreated={(key) => {
            const { id, name, createdAt } = key;
            update((keys) => [{ id, name, createdAt, lastUsedAt: null }, ...keys]);
            setCreated(key);
          }}
          onClose={() => {
            setNaming(false);
          }}
        />
      )}
    </Page>
  );
}

interface NewKeySheetProps {
  onCreated: (key: NewShortcutKey) => void;
  /** Closes the sheet: after «Отмена», Esc, or once the key is there. */
  onClose: () => void;
}

/** «Новый ключ»: the name of the phone it is for, required; a failure keeps it to try again. */
function NewKeySheet({ onCreated, onClose }: NewKeySheetProps) {
  const { t } = useTranslation();
  const lines = useFooterLines();
  const [name, setName] = useState('');
  const [creating, setCreating] = useState(false);
  const [failure, setFailure] = useState<unknown>();
  const { fieldMessages, formMessage } =
    failure === undefined
      ? { fieldMessages: {}, formMessage: undefined }
      : failureMessages(failure, ['name']);

  async function create() {
    setCreating(true);
    setFailure(undefined);
    try {
      onCreated(await createShortcutKey(name.trim()));
      onClose();
    } catch (reason: unknown) {
      setFailure(reason);
      setCreating(false);
    }
  }

  return (
    <Sheet
      open
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
      title={t('links.shortcut.newTitle')}
      onDone={() => void create()}
      doneDisabled={name.trim() === ''}
      busy={creating}
      focusFirstField={false}
    >
      <GroupedSection
        messages={lines.form({
          fields: ['name'],
          fieldErrors: fieldMessages,
          formError: formMessage,
          hints: { name: t('links.shortcut.deviceHint') },
          announce: true,
        })}
      >
        <InputRow
          label={t('links.shortcut.device')}
          name="name"
          autoComplete="off"
          value={name}
          onChange={setName}
        />
      </GroupedSection>
    </Sheet>
  );
}

/**
 * Whether the Member has a Shortcut key, for the row in «Настройки»; `false` while loading and when
 * it can't be known.
 */
export function useHasShortcutKey(): boolean {
  const { load } = useLoad(fetchShortcutKeys);
  return load.status === 'ready' && load.value.length > 0;
}
