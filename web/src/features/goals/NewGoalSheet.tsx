import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { fieldMessageKey, type FieldMessages } from '@/shared/api';
import { parseDecimal } from '@/shared/numbers';
import {
  GroupedSection,
  InputRow,
  SegmentedControl,
  SelectRow,
  Sheet,
  TextAreaRow,
  useFooterLines,
} from '@/shared/ui';
import { lifeAreaOptions, NO_AREA } from './goalLifeArea';
import { newGoalYears } from './goalRules';
import { PROGRESS_KINDS, type NewGoal, type ProgressKind } from './useGoals';
import type { Habit } from './useHabits';
import type { LifeArea } from './useLifeAreas';

type Field = 'name' | 'start' | 'target' | 'habitId' | 'checkInTarget';
const FIELDS: readonly Field[] = ['name', 'start', 'target', 'habitId', 'checkInTarget'];

/** «Привычка» while none is chosen. */
const NO_HABIT = '';

interface NewGoalSheetProps {
  /** The new Goal's id, made once when the sheet opened (S3). */
  id: string;
  /** The year chosen at first: the year the hub shows, if it takes new Goals (`newGoalYear`). */
  year: number;
  /** The Member's Life areas, in order: the «Сфера» choices after «Без сферы». */
  areas: readonly LifeArea[];
  /** The Member's Habits, in order: the «Привычка» choices of «По привычке». */
  habits: readonly Habit[];
  /** Saves the Goal in the local store and the Outbox; resolves at once, offline too. */
  create: (id: string, goal: NewGoal) => Promise<unknown>;
  /** Closes the sheet: after «Отмена», Esc, or once saved. */
  onClose: () => void;
}

/**
 * «Новая цель»: «Название» (required), «Зачем», «Сфера» («Без сферы» unless chosen), «Год» (this
 * year and next, by the device's date, from November only: before it, hidden and this year) and «Как считать»: «Число» with «Старт» and «Цель»
 * (required, a decimal comma accepted, the target other than the start) and «Единица»; «По
 * привычке» with «Привычка» («Не выбрана» until one is chosen; saving then says «Выберите
 * привычку») and «Сколько отметок» (a whole number from 1); «По задачам»; or «Без прогресса».
 * Saved only with «Готово».
 */
export function NewGoalSheet({
  id,
  year: shownYear,
  areas,
  habits,
  create,
  onClose,
}: NewGoalSheetProps) {
  const { t } = useTranslation();
  const lines = useFooterLines();
  const years = newGoalYears(new Date());
  const [name, setName] = useState('');
  const [why, setWhy] = useState('');
  const [area, setArea] = useState(NO_AREA);
  const [year, setYear] = useState(String(shownYear));
  const [kind, setKind] = useState<ProgressKind>('NUMBER');
  const [start, setStart] = useState('');
  const [target, setTarget] = useState('');
  const [unit, setUnit] = useState('');
  const [habitId, setHabitId] = useState(NO_HABIT);
  const [checkInTarget, setCheckInTarget] = useState('');
  const [fieldErrors, setFieldErrors] = useState<FieldMessages<Field>>({});

  async function done() {
    const errors: FieldMessages<Field> = {};
    if (name.trim() === '') errors.name = fieldMessageKey('required');
    const startValue = parseDecimal(start);
    const targetValue = parseDecimal(target);
    if (kind === 'NUMBER') {
      if (startValue === undefined) errors.start = numberError(start);
      if (targetValue === undefined) errors.target = numberError(target);
      else if (targetValue === startValue) errors.target = 'goals.goal.targetEqualsStart';
    }
    const checkInTargetValue = parseDecimal(checkInTarget);
    if (kind === 'FROM_HABIT') {
      if (habitId === NO_HABIT) errors.habitId = 'goals.goal.habitRequired';
      if (
        checkInTargetValue === undefined ||
        !Number.isInteger(checkInTargetValue) ||
        checkInTargetValue < 1
      ) {
        errors.checkInTarget = numberError(checkInTarget);
      }
    }
    setFieldErrors(errors);
    if (Object.keys(errors).length > 0) return;

    await create(id, {
      year: Number(year),
      name,
      why,
      lifeAreaId: area === NO_AREA ? null : area,
      progressKind: kind,
      ...(kind === 'NUMBER' &&
        startValue !== undefined &&
        targetValue !== undefined && {
          numbers: { start: startValue, target: targetValue, unit },
        }),
      ...(kind === 'FROM_HABIT' &&
        checkInTargetValue !== undefined && { fromHabit: { habitId, target: checkInTargetValue } }),
    });
    onClose();
  }

  return (
    <Sheet
      open
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
      title={t('goals.goal.newTitle')}
      onDone={() => void done()}
    >
      <GroupedSection messages={lines.form({ fields: FIELDS, fieldErrors })}>
        <InputRow
          label={t('goals.goal.name')}
          name="name"
          autoComplete="off"
          value={name}
          onChange={setName}
        />
        <TextAreaRow label={t('goals.goal.why')} name="why" value={why} onChange={setWhy} />
        <SelectRow
          label={t('goals.goal.area')}
          name="lifeAreaId"
          options={lifeAreaOptions(t, areas)}
          value={area}
          onChange={setArea}
        />
        {years.length > 1 && (
          <SegmentedControl
            label={t('goals.goal.year')}
            name="year"
            options={years.map((value) => ({
              value: String(value),
              label: String(value),
            }))}
            value={year}
            onChange={setYear}
          />
        )}
        <SelectRow
          label={t('goals.goal.kind')}
          name="progressKind"
          options={PROGRESS_KINDS.map((value) => ({
            value,
            label: t(`goals.goal.kinds.${value}`),
          }))}
          value={kind}
          onChange={setKind}
        />
        {kind === 'NUMBER' && (
          <>
            <InputRow
              label={t('goals.goal.start')}
              name="start"
              inputMode="decimal"
              autoComplete="off"
              value={start}
              onChange={setStart}
            />
            <InputRow
              label={t('goals.goal.target')}
              name="target"
              inputMode="decimal"
              autoComplete="off"
              value={target}
              onChange={setTarget}
            />
            <InputRow
              label={t('goals.goal.unit')}
              name="unit"
              autoComplete="off"
              placeholder={t('goals.goal.unitExample')}
              value={unit}
              onChange={setUnit}
            />
          </>
        )}
        {kind === 'FROM_HABIT' && (
          <>
            <SelectRow
              label={t('goals.goal.habit')}
              name="habitId"
              options={[
                { value: NO_HABIT, label: t('goals.goal.noHabit') },
                ...habits.map((habit) => ({ value: habit.id, label: habit.name })),
              ]}
              value={habitId}
              onChange={setHabitId}
            />
            <InputRow
              label={t('goals.goal.checkIns')}
              name="checkInTarget"
              inputMode="decimal"
              autoComplete="off"
              value={checkInTarget}
              onChange={setCheckInTarget}
            />
          </>
        )}
      </GroupedSection>
    </Sheet>
  );
}

/** A number field's message: «Заполните это поле» while empty, otherwise not a number. */
function numberError(text: string) {
  return fieldMessageKey(text.trim() === '' ? 'required' : 'value.invalid');
}
