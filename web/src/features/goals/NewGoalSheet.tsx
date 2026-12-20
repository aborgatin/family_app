import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { fieldMessageKey, type FieldMessages } from '@/shared/api';
import {
  GroupedSection,
  InputRow,
  SegmentedControl,
  SelectRow,
  Sheet,
  TextAreaRow,
  useFooterLines,
} from '@/shared/ui';
import { parseDecimal } from './goalRules';
import { PROGRESS_KINDS, type NewGoal, type ProgressKind } from './useGoals';
import type { LifeArea } from './useLifeAreas';

type Field = 'name' | 'start' | 'target';
const FIELDS: readonly Field[] = ['name', 'start', 'target'];

/** The «Сфера» choice that is no Life area. */
const NO_AREA = '';

interface NewGoalSheetProps {
  /** The new Goal's id, made once when the sheet opened (S3). */
  id: string;
  /** The year chosen at first: the year the hub shows. */
  year: number;
  /** The Member's Life areas, in order: the «Сфера» choices after «Без сферы». */
  areas: readonly LifeArea[];
  /** Saves the Goal in the local store and the Outbox; resolves at once, offline too. */
  create: (id: string, goal: NewGoal) => Promise<unknown>;
  /** Closes the sheet: after «Отмена», Esc, or once saved. */
  onClose: () => void;
}

/**
 * «Новая цель»: «Название» (required), «Зачем», «Сфера» («Без сферы» unless chosen), «Год» (this
 * year or next, by the device's date) and «Как считать»: «Число» with «Старт» and «Цель»
 * (required, a decimal comma accepted, the target other than the start) and «Единица», or «Без
 * прогресса». Saved only with «Готово».
 */
export function NewGoalSheet({ id, year: shownYear, areas, create, onClose }: NewGoalSheetProps) {
  const { t } = useTranslation();
  const lines = useFooterLines();
  const thisYear = new Date().getFullYear();
  const [name, setName] = useState('');
  const [why, setWhy] = useState('');
  const [area, setArea] = useState(NO_AREA);
  const [year, setYear] = useState(String(shownYear));
  const [kind, setKind] = useState<ProgressKind>('NUMBER');
  const [start, setStart] = useState('');
  const [target, setTarget] = useState('');
  const [unit, setUnit] = useState('');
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
          options={[
            { value: NO_AREA, label: t('goals.goal.noArea') },
            ...areas.map((a) => ({ value: a.id, label: a.name })),
          ]}
          value={area}
          onChange={setArea}
        />
        <SegmentedControl
          label={t('goals.goal.year')}
          name="year"
          options={[thisYear, thisYear + 1].map((value) => ({
            value: String(value),
            label: String(value),
          }))}
          value={year}
          onChange={setYear}
        />
        <SegmentedControl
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
      </GroupedSection>
    </Sheet>
  );
}

/** A number field's message: «Заполните это поле» while empty, otherwise not a number. */
function numberError(text: string) {
  return fieldMessageKey(text.trim() === '' ? 'required' : 'value.invalid');
}
