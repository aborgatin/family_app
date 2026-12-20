import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { fieldMessageKey, type FieldMessages } from '@/shared/api';
import {
  GroupedSection,
  InputRow,
  SegmentedControl,
  SelectRow,
  Sheet,
  useFooterLines,
} from '@/shared/ui';
import { lifeAreaOptions, NO_AREA } from './goalLifeArea';
import { HABIT_PERIODS, MOST_TIMES, type HabitPeriod } from './habitRules';
import { timesText } from './habitTexts';
import type { NewHabit } from './useHabits';
import type { LifeArea } from './useLifeAreas';

type Field = 'name';
const FIELDS: readonly Field[] = ['name'];

/** «Сколько раз» at first, for each period. */
const DEFAULT_TIMES: Readonly<Record<HabitPeriod, number>> = { DAY: 1, WEEK: 3, MONTH: 4 };

interface NewHabitSheetProps {
  /** The new Habit's id, made once when the sheet opened (S3). */
  id: string;
  /** The Member's Life areas, in order: the «Сфера» choices after «Без сферы». */
  areas: readonly LifeArea[];
  /** Saves the Habit in the local store and the Outbox; resolves at once, offline too. */
  create: (id: string, habit: NewHabit) => Promise<unknown>;
  /** Closes the sheet: after «Отмена», Esc, or once saved. */
  onClose: () => void;
}

/**
 * «Новая привычка»: «Название» (required), «Сфера» («Без сферы» unless chosen) and «Как часто»:
 * «Раз в день», «В неделю» or «В месяц», the last two with «Сколько раз» (1–7 a week, 1–28 a
 * month, «3 раза в неделю»). Saved only with «Готово».
 */
export function NewHabitSheet({ id, areas, create, onClose }: NewHabitSheetProps) {
  const { t } = useTranslation();
  const lines = useFooterLines();
  const [name, setName] = useState('');
  const [area, setArea] = useState(NO_AREA);
  const [period, setPeriod] = useState<HabitPeriod>('DAY');
  const [times, setTimes] = useState(DEFAULT_TIMES.DAY);
  const [fieldErrors, setFieldErrors] = useState<FieldMessages<Field>>({});

  async function done() {
    const errors: FieldMessages<Field> = {};
    if (name.trim() === '') errors.name = fieldMessageKey('required');
    setFieldErrors(errors);
    if (Object.keys(errors).length > 0) return;

    await create(id, {
      name,
      lifeAreaId: area === NO_AREA ? null : area,
      period,
      timesPerPeriod: times,
    });
    onClose();
  }

  return (
    <Sheet
      open
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
      title={t('goals.habits.newTitle')}
      onDone={() => void done()}
    >
      <GroupedSection messages={lines.form({ fields: FIELDS, fieldErrors })}>
        <InputRow
          label={t('goals.habits.name')}
          name="name"
          autoComplete="off"
          value={name}
          onChange={setName}
        />
        <SelectRow
          label={t('goals.habits.area')}
          name="lifeAreaId"
          options={lifeAreaOptions(t, areas)}
          value={area}
          onChange={setArea}
        />
        <SegmentedControl
          label={t('goals.habits.period')}
          name="period"
          options={HABIT_PERIODS.map((value) => ({
            value,
            label: t(`goals.habits.periods.${value}`),
          }))}
          value={period}
          onChange={(value) => {
            setPeriod(value);
            setTimes(DEFAULT_TIMES[value]);
          }}
        />
        {period !== 'DAY' && (
          <SelectRow
            label={t('goals.habits.times')}
            name="timesPerPeriod"
            options={Array.from({ length: MOST_TIMES[period] }, (_, index) => ({
              value: String(index + 1),
              label: timesText(t, period, index + 1),
            }))}
            value={String(times)}
            onChange={(value) => {
              setTimes(Number(value));
            }}
          />
        )}
      </GroupedSection>
    </Sheet>
  );
}
