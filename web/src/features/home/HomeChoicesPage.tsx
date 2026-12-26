import { useCallback, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { useLocation } from 'react-router';
import { SETTINGS_APPEARANCE_PATH } from '@/features/settings';
import {
  GroupedSection,
  IconSquare,
  LoadingRow,
  openedFromBack,
  Page,
  Sections,
  SortableList,
  SwitchRow,
  useAutoSaveChoice,
  useEditableList,
  useFooterLines,
  useReportFailure,
  useRowFailures,
  type ReportFailure,
  type SectionMessage,
  type SortableRow,
} from '@/shared/ui';
import type { Choosable, Chosen, HomeChoices } from './useHomeChoices';
import { useHomeLayout } from './useHomeLayout';

/**
 * The screen «Главный экран» (`HOME_CHOICES_PATH`): «Блоки», the Home blocks (#237), and under them
 * «Разделы», the Modules (#234), each with a switch, whether this Member's Home shows it, and a drag
 * handle, its place there; an upcoming Module is marked «Скоро», a trial one «Пробуем». The footers
 * say why «Разделы» isn't on Home: every Module is hidden, or the block is; and why a switch is
 * disabled: it is the last way to the Lists (`useHomeLayout`). Opened from «Изменить»
 * on Home, back goes there; otherwise to «Оформление».
 */
export function HomeChoicesPage() {
  const { t } = useTranslation();
  const back = openedFromBack(useLocation().state) ?? {
    to: SETTINGS_APPEARANCE_PATH,
    title: t('settings.appearance.title'),
  };
  const { blocks, modules } = useHomeLayout();
  const modulesBlock = blocks.items?.find((block) => block.id === 'modules');
  const locked = [...(blocks.items ?? []), ...(modules.items ?? [])]
    .filter((item) => item.locked === true)
    .map((item) => item.code);
  const noModule = modules.items?.every((module) => !module.shown) === true;

  return (
    <Page title={t('home.choices.title')} back={back}>
      <Sections>
        <ChoiceList
          header={t('home.choices.blocks')}
          choices={blocks}
          rowOf={(block) => ({ label: t(block.label) })}
          about={[
            modulesBlock?.shown === true &&
              noModule && { text: t('home.choices.allModulesOff'), row: modulesBlock.code },
            locked.includes('block:pinned') && {
              text: t('home.choices.pinnedLocked'),
              row: 'block:pinned',
            },
            locked.includes('block:modules') && {
              text: t('home.choices.modulesBlockLocked'),
              row: 'block:modules',
            },
            { text: t('home.choices.blocksAbout') },
          ]}
        />
        <ChoiceList
          header={t('home.sections')}
          choices={modules}
          rowOf={(module) => ({
            label: t(module.label),
            leading: <IconSquare icon={module.icon} color={module.color} />,
            ...(module.state !== 'live' && { badge: t(`home.state.${module.state}`) }),
          })}
          about={[
            modulesBlock?.shown === false && { text: t('home.choices.modulesBlockOff') },
            locked.includes('lists') && { text: t('home.choices.listsLocked'), row: 'lists' },
            { text: t('home.choices.modulesAbout') },
          ]}
        />
      </Sections>
    </Page>
  );
}

/** How a row of a `ChoiceList` looks, its texts already translated. */
interface ChoiceLook {
  label: string;
  leading?: ReactNode;
  badge?: string;
}

interface ChoiceListProps<T extends Choosable> {
  /** Already translated. */
  header: string;
  choices: HomeChoices<T>;
  rowOf: (item: Chosen<T>) => ChoiceLook;
  /** The footer's lines, under any failure. */
  about: readonly (SectionMessage | false)[];
}

/**
 * One list of the screen, a row per thing to show or hide. The rows come once a pull has brought
 * the choices made on other devices, at once on any device that has synced, offline too.
 */
function ChoiceList<T extends Choosable>({ header, choices, rowOf, about }: ChoiceListProps<T>) {
  const { items, pulled, setShown, move } = choices;
  const lines = useFooterLines();
  const list = useEditableList();
  const failures = useRowFailures();
  const ready = items !== undefined && pulled;

  return (
    <GroupedSection
      header={header}
      edit="always"
      messages={[...failures.messages, lines.failure(list.error), ...about]}
      {...(!ready && { after: <LoadingRow /> })}
    >
      {ready && (
        <SortableList
          items={items}
          itemId={(item) => item.code}
          itemTitle={(item) => rowOf(item).label}
          onMove={(item, to) => list.attempt(() => move(item.code, to))}
        >
          {(item, sortable) => (
            <ChoiceRow
              code={item.code}
              shown={item.shown}
              locked={item.locked === true}
              look={rowOf(item)}
              sortable={sortable}
              setShown={setShown}
              onFailure={failures.report}
            />
          )}
        </SortableList>
      )}
    </GroupedSection>
  );
}

interface ChoiceRowProps {
  code: string;
  shown: boolean;
  /** Can't be switched off now: the switch is disabled. */
  locked: boolean;
  look: ChoiceLook;
  sortable: SortableRow;
  setShown: (code: string, shown: boolean) => Promise<void>;
  /** Tells the section about this row's failed save (or that it cleared), for its footer. */
  onFailure: ReportFailure;
}

function ChoiceRow({ code, shown, locked, look, sortable, setShown, onFailure }: ChoiceRowProps) {
  const toggle = useAutoSaveChoice<boolean>({
    name: code,
    saved: shown,
    save: useCallback(
      async (next: boolean) => {
        await setShown(code, next);
        return next;
      },
      [code, setShown],
    ),
  });
  useReportFailure(onFailure, code, toggle.failure);

  return <SwitchRow {...look} sortable={sortable} disabled={locked} {...toggle.control} />;
}
