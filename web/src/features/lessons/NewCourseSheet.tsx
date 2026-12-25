import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useSession } from '@/features/auth';
import { useChildren } from '@/features/children';
import { fieldMessageKey, type FieldMessages } from '@/shared/api';
import { parseDecimal, type Currency } from '@/shared/numbers';
import {
  GroupedSection,
  IconChoice,
  IconSquare,
  InputRow,
  ListRow,
  Sections,
  SelectRow,
  Sheet,
  StepperRow,
  SumRow,
  useFooterLines,
  WeekdayRow,
  type IconPicture,
  type IconValue,
  type Weekday,
} from '@/shared/ui';
import { DEFAULT_COURSE_ICON, DUE_AT, type DueAt } from './courseRows';
import type { NewCourse } from './useCourses';

type Field = 'name' | 'person' | 'packageSum';

/** «Кто занимается» until someone is chosen. */
const NOBODY = '';

/** The most Lessons in a Package, already paid for or owed, as the server allows. */
const MOST_LESSONS = 100;
const HIGHEST_SUM = 1_000_000;

interface NewCourseSheetProps {
  /** The new Course's id, made once when the sheet opened (S3). */
  id: string;
  /** The Child chosen in «Кто занимается» as the sheet opens; nobody without it. */
  childId?: string;
  /** Saves the Course in the local store and the Outbox; resolves at once, offline too. */
  create: (id: string, course: NewCourse) => Promise<unknown>;
  /** Closes the sheet: after «Отмена», Esc, or once saved. */
  onClose: () => void;
}

/**
 * «Новое занятие»: the name and «Кто занимается» (a Child or the Member themselves), both required,
 * the icon; «Расписание», any weekdays or none; «Обычно платим», the Package, 8 Lessons and no sum
 * unless changed; «Учёт», the Lessons already paid for (below zero: owed) and at which Lesson to
 * remind of a Payment. Saved only with «Готово».
 */
export function NewCourseSheet({ id, childId, create, onClose }: NewCourseSheetProps) {
  const { t } = useTranslation();
  const lines = useFooterLines();
  const member = useSession().session.member;
  const children = useChildren().load;
  const [name, setName] = useState('');
  const [person, setPerson] = useState(childId ?? NOBODY);
  const [icon, setIcon] = useState<IconValue<IconPicture>>(DEFAULT_COURSE_ICON);
  const [choosingIcon, setChoosingIcon] = useState(false);
  const [weekdays, setWeekdays] = useState<Weekday[]>([]);
  const [packageLessons, setPackageLessons] = useState(8);
  const [sum, setSum] = useState('');
  const [currency, setCurrency] = useState<Currency>('EUR');
  const [alreadyPaid, setAlreadyPaid] = useState(0);
  const [dueAt, setDueAt] = useState<DueAt>('FIRST_UNPAID');
  const [fieldErrors, setFieldErrors] = useState<FieldMessages<Field>>({});

  async function done() {
    const packageSum = sum.trim() === '' ? null : parseSum(sum);
    const errors: FieldMessages<Field> = {};
    if (name.trim() === '') errors.name = fieldMessageKey('required');
    if (person === NOBODY) errors.person = 'lessons.personRequired';
    if (packageSum === undefined) errors.packageSum = 'lessons.sumInvalid';
    setFieldErrors(errors);
    if (Object.keys(errors).length > 0 || packageSum === undefined) return;

    await create(id, {
      person: person === member?.id ? { memberId: person } : { childId: person },
      name: name.trim(),
      icon: icon.icon,
      iconColor: icon.color,
      weekdays,
      packageLessons,
      packageSum,
      packageCurrency: currency,
      alreadyPaid,
      dueAt,
    });
    onClose();
  }

  return (
    <Sheet
      open
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
      title={t('lessons.add')}
      onDone={() => void done()}
    >
      <Sections>
        <GroupedSection messages={lines.form({ fields: ['name', 'person'], fieldErrors })}>
          <InputRow
            label={t('lessons.name')}
            name="name"
            autoComplete="off"
            value={name}
            onChange={setName}
          />
          <SelectRow
            label={t('lessons.person')}
            name="person"
            options={[
              { value: NOBODY, label: t('lessons.choosePerson') },
              ...(children.status === 'ready' ? children.value : []).map((child) => ({
                value: child.id,
                label: child.name,
              })),
              ...(member === null ? [] : [{ value: member.id, label: member.displayName }]),
            ]}
            value={person}
            onChange={setPerson}
          />
          <ListRow
            title={t('lessons.icon')}
            value={<IconSquare {...icon} />}
            onClick={() => {
              setChoosingIcon(true);
            }}
          />
        </GroupedSection>
        <GroupedSection header={t('lessons.schedule')}>
          <WeekdayRow
            label={t('lessons.weekdays')}
            name="weekdays"
            value={weekdays}
            onChange={setWeekdays}
          />
        </GroupedSection>
        <GroupedSection
          header={t('lessons.package')}
          messages={lines.form({ fields: ['packageSum'], fieldErrors })}
        >
          <StepperRow
            label={t('lessons.packageLessons')}
            value={packageLessons}
            min={1}
            max={MOST_LESSONS}
            onChange={setPackageLessons}
            lessLabel={t('lessons.lessLessons')}
            moreLabel={t('lessons.moreLessons')}
          />
          <SumRow
            label={t('lessons.sum')}
            name="packageSum"
            value={sum}
            onChange={setSum}
            currency={currency}
            onCurrencyChange={setCurrency}
          />
        </GroupedSection>
        <GroupedSection header={t('lessons.count')}>
          <StepperRow
            label={t('lessons.alreadyPaid')}
            value={alreadyPaid}
            min={-MOST_LESSONS}
            max={MOST_LESSONS}
            onChange={setAlreadyPaid}
            lessLabel={t('lessons.lessLessons')}
            moreLabel={t('lessons.moreLessons')}
          />
          <SelectRow
            label={t('lessons.dueAt.label')}
            name="dueAt"
            options={DUE_AT.map((value) => ({ value, label: t(`lessons.dueAt.${value}`) }))}
            value={dueAt}
            onChange={setDueAt}
            stacked
          />
        </GroupedSection>
      </Sections>
      <IconChoice
        open={choosingIcon}
        onOpenChange={setChoosingIcon}
        value={icon}
        onChange={(pick) => {
          setIcon((before) => ({ ...before, ...pick }));
        }}
      />
    </Sheet>
  );
}

/** The sum as typed, above 0 and up to 1 000 000 with two decimals; `undefined` for any other. */
function parseSum(text: string): number | undefined {
  const sum = parseDecimal(text);
  if (sum === undefined || sum <= 0 || sum > HIGHEST_SUM) return undefined;
  return Number(sum.toFixed(2)) === sum ? sum : undefined;
}
