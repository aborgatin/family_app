import { useState, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import type { FieldMessages } from '@/shared/api';
import {
  GroupedSection,
  IconChoice,
  IconSquare,
  InputRow,
  ListRow,
  SelectRow,
  StepperRow,
  SumRow,
  useFooterLines,
  WeekdayRow,
} from '@/shared/ui';
import type { CourseInput, SharedField } from './courseInput';
import { DUE_AT } from './courseRows';
import { MOST_LESSONS } from './lessonLimits';

/** The fields with messages: the shared ones and those of the rows each form adds. */
export type CourseField = SharedField | 'person' | 'appliesFrom';

interface CourseFieldsProps {
  input: CourseInput;
  onChange: (input: CourseInput) => void;
  fieldErrors: FieldMessages<CourseField>;
  /** Without «Расписание»: a finished Course has none to change. */
  noSchedule?: boolean;
  /** The row `person`, after the name. */
  person?: ReactNode;
  /** The row `appliesFrom`, after the weekdays. */
  appliesFrom?: ReactNode;
  /** The row above «Напоминать». */
  alreadyPaid?: ReactNode;
}

/**
 * The groups of a Course's form, the same in «Новое занятие» and «Изменить»: the name and the icon;
 * «Расписание», any weekdays or none; «Обычно платим», the Package; «Учёт», at which Lesson to
 * remind of a Payment. Each form puts its own rows in their places.
 */
export function CourseFields({
  input,
  onChange,
  fieldErrors,
  noSchedule = false,
  person,
  appliesFrom,
  alreadyPaid,
}: CourseFieldsProps) {
  const { t } = useTranslation();
  const lines = useFooterLines();
  const [choosingIcon, setChoosingIcon] = useState(false);
  const change = (changed: Partial<CourseInput>) => {
    onChange({ ...input, ...changed });
  };

  return (
    <>
      <GroupedSection messages={lines.form({ fields: ['name', 'person'], fieldErrors })}>
        <InputRow
          label={t('lessons.name')}
          name="name"
          autoComplete="off"
          value={input.name}
          onChange={(name) => {
            change({ name });
          }}
        />
        {person}
        <ListRow
          title={t('lessons.icon')}
          value={<IconSquare {...input.icon} />}
          onClick={() => {
            setChoosingIcon(true);
          }}
        />
      </GroupedSection>
      {!noSchedule && (
        <GroupedSection
          header={t('lessons.schedule')}
          messages={lines.form({ fields: ['appliesFrom'], fieldErrors })}
        >
          <WeekdayRow
            label={t('lessons.weekdays')}
            name="weekdays"
            value={input.weekdays}
            onChange={(weekdays) => {
              change({ weekdays });
            }}
          />
          {appliesFrom}
        </GroupedSection>
      )}
      <GroupedSection
        header={t('lessons.package')}
        messages={lines.form({ fields: ['packageSum'], fieldErrors })}
      >
        <StepperRow
          label={t('lessons.packageLessons')}
          value={input.packageLessons}
          min={1}
          max={MOST_LESSONS}
          onChange={(packageLessons) => {
            change({ packageLessons });
          }}
          lessLabel={t('lessons.lessLessons')}
          moreLabel={t('lessons.moreLessons')}
        />
        <SumRow
          label={t('lessons.sum')}
          name="packageSum"
          value={input.sum}
          onChange={(sum) => {
            change({ sum });
          }}
          currency={input.currency}
          onCurrencyChange={(currency) => {
            change({ currency });
          }}
        />
      </GroupedSection>
      <GroupedSection header={t('lessons.count')}>
        {alreadyPaid}
        <SelectRow
          label={t('lessons.dueAt.label')}
          name="dueAt"
          options={DUE_AT.map((value) => ({ value, label: t(`lessons.dueAt.${value}`) }))}
          value={input.dueAt}
          onChange={(dueAt) => {
            change({ dueAt });
          }}
          stacked
        />
      </GroupedSection>
      <IconChoice
        open={choosingIcon}
        onOpenChange={setChoosingIcon}
        value={input.icon}
        onChange={(pick) => {
          change({ icon: { ...input.icon, ...pick } });
        }}
      />
    </>
  );
}
