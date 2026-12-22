import { useCallback } from 'react';
import { useTranslation } from 'react-i18next';
import { useLocation } from 'react-router';
import { SETTINGS_PATH } from '@/features/settings';
import {
  GroupedSection,
  IconSquare,
  LoadingRow,
  openedFromBack,
  Page,
  SortableList,
  SwitchRow,
  useAutoSaveChoice,
  useEditableList,
  useFooterLines,
  useReportFailure,
  useRowFailures,
  type ReportFailure,
  type SortableRow,
} from '@/shared/ui';
import type { ModuleId } from './modules';
import { useModules, type ChosenModule } from './useModules';

/**
 * The screen «Разделы» (`MODULES_PATH`, #234): every Module with a switch, whether this Member's
 * Home shows it, and a drag handle, its place there; an upcoming one is marked «Скоро», a trial one
 * «Пробуем». Opened from «Изменить» on Home, back goes there; otherwise to Settings. The rows come once a pull has brought
 * the choices made on other devices, at once on any device that has synced, offline too.
 */
export function ModulesPage() {
  const { t } = useTranslation();
  const back = openedFromBack(useLocation().state) ?? {
    to: SETTINGS_PATH,
    title: t('settings.title'),
  };
  const lines = useFooterLines();
  const { modules, pulled, setShown, move } = useModules();
  const ready = modules !== undefined && pulled;
  const list = useEditableList();
  const failures = useRowFailures();

  return (
    <Page title={t('home.sections')} back={back}>
      <GroupedSection
        label={t('home.sections')}
        edit="always"
        messages={[
          ...failures.messages,
          lines.failure(list.error),
          { text: t('home.modulesAbout') },
        ]}
        {...(!ready && { after: <LoadingRow /> })}
      >
        {ready && (
          <SortableList
            items={modules}
            itemId={(module) => module.id}
            itemTitle={(module) => t(module.label)}
            onMove={(module, to) => list.attempt(() => move(module.id, to))}
          >
            {(module, sortable) => (
              <ModuleRow
                module={module}
                sortable={sortable}
                setShown={setShown}
                onFailure={failures.report}
              />
            )}
          </SortableList>
        )}
      </GroupedSection>
    </Page>
  );
}

interface ModuleRowProps {
  module: ChosenModule;
  sortable: SortableRow;
  setShown: (module: ModuleId, shown: boolean) => Promise<void>;
  /** Tells the section about this row's failed save (or that it cleared), for its footer. */
  onFailure: ReportFailure;
}

function ModuleRow({ module, sortable, setShown, onFailure }: ModuleRowProps) {
  const { t } = useTranslation();
  const { id } = module;
  const toggle = useAutoSaveChoice<boolean>({
    name: id,
    saved: module.shown,
    save: useCallback(
      async (shown: boolean) => {
        await setShown(id, shown);
        return shown;
      },
      [id, setShown],
    ),
  });
  useReportFailure(onFailure, id, toggle.failure);

  return (
    <SwitchRow
      label={t(module.label)}
      leading={<IconSquare icon={module.icon} color={module.color} />}
      {...(module.state !== 'live' && { badge: t(`home.state.${module.state}`) })}
      sortable={sortable}
      {...toggle.control}
    />
  );
}
