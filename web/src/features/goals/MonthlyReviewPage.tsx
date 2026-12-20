import { useCallback } from 'react';
import { useTranslation } from 'react-i18next';
import { Navigate, useParams } from 'react-router';
import { useGoalStepsDoneAt } from '@/features/lists';
import { isMonth, monthAndYear, previousMonth } from '@/shared/dates';
import {
  autoSaveMessages,
  GroupedSection,
  ListRow,
  LoadingRow,
  Page,
  Sections,
  SelectRow,
  TextAreaRow,
  useAutoSaveChoice,
  useAutoSaveText,
  useReportFailure,
  useRowFailures,
  type ReportFailure,
} from '@/shared/ui';
import { GOALS_PATH } from './goalsPaths';
import { isReviewable } from './reviewMonth';
import { reviewSummary } from './reviewSummary';
import { useAreaRatings, valueOf } from './useAreaRatings';
import { useCheckIns } from './useCheckIns';
import { useGoals } from './useGoals';
import { useGoalsSwitch } from './useGoalsSwitch';
import { useHabits } from './useHabits';
import { useLifeAreas, type LifeArea } from './useLifeAreas';
import { REVIEW_ANSWERS, useMonthlyReviews, type ReviewAnswer } from './useMonthlyReviews';

interface MonthlyReviewPageProps {
  /** Path of Home, where the screen goes while the Goals switch is off. */
  homePath: string;
}

/**
 * A Monthly review «Итоги: ноябрь 2026» (`/goals/reviews/:month`), back to the hub: «Оценки», a
 * 1–10 select per Life area, «Как прошёл месяц» (the summary), then the three answers. Months other
 * than the current and the previous one are read-only. A path that is no month goes to the hub;
 * while the Goals switch is off, to Home.
 */
export function MonthlyReviewPage({ homePath }: MonthlyReviewPageProps) {
  const { t } = useTranslation();
  const { month = '' } = useParams();
  const { enabled } = useGoalsSwitch();
  if (enabled === false) return <Navigate to={homePath} replace />;
  if (!isMonth(month)) return <Navigate to={GOALS_PATH} replace />;
  return (
    <Page
      title={t('goals.review.title', { month: monthAndYear(month) })}
      back={{ to: GOALS_PATH, title: t('goals.title') }}
    >
      <Sections>
        <RatingsSection month={month} />
        <SummarySection month={month} />
        <AnswersSections month={month} />
      </Sections>
    </Page>
  );
}

/** The rating's choices: «—» (none), then 1 to 10. */
function useRatingOptions() {
  const { t } = useTranslation();
  return [
    { value: '', label: t('goals.review.unrated') },
    ...Array.from({ length: 10 }, (_, index) => ({
      value: String(index + 1),
      label: String(index + 1),
    })),
  ];
}

function RatingsSection({ month }: { month: string }) {
  const { t } = useTranslation();
  const areas = useLifeAreas().load;
  const { load: ratings, rate } = useAreaRatings();
  const failures = useRowFailures();
  const options = useRatingOptions();
  const ratable = isReviewable(month, new Date());

  const loaded = areas.status === 'ready' && ratings.status === 'ready';
  const lifeAreas = areas.status === 'ready' ? areas.value : [];
  const values = ratings.status === 'ready' ? ratings.value : [];

  return (
    <GroupedSection
      header={t('goals.review.ratings')}
      messages={[
        ...failures.messages,
        loaded && lifeAreas.length === 0 && { text: t('goals.areas.empty') },
      ]}
    >
      {!loaded ? (
        <LoadingRow />
      ) : (
        lifeAreas.map((area) => (
          <RatingRow
            key={area.id}
            area={area}
            month={month}
            value={valueOf(values, area, month)}
            before={valueOf(values, area, previousMonth(month))}
            options={options}
            disabled={!ratable}
            rate={rate}
            onFailure={failures.report}
          />
        ))
      )}
    </GroupedSection>
  );
}

interface RatingRowProps {
  area: LifeArea;
  month: string;
  /** This month's rating, `null` without one. */
  value: number | null;
  /** The previous month's, shown as «было N». */
  before: number | null;
  options: readonly { value: string; label: string }[];
  disabled: boolean;
  rate: (area: LifeArea, month: string, value: number | null) => Promise<number | null>;
  onFailure: ReportFailure;
}

function RatingRow({
  area,
  month,
  value,
  before,
  options,
  disabled,
  rate,
  onFailure,
}: RatingRowProps) {
  const { t } = useTranslation();
  const save = useCallback(
    async (choice: string) =>
      choiceOf(await rate(area, month, choice === '' ? null : Number(choice))),
    [area, month, rate],
  );
  const choice = useAutoSaveChoice({ name: area.id, saved: choiceOf(value), save });
  useReportFailure(onFailure, area.id, choice.failure);
  return (
    <SelectRow
      label={area.name}
      options={options}
      {...choice.control}
      disabled={disabled}
      {...(area.anchor !== null && { subtitle: area.anchor })}
      {...(before !== null && { hint: t('goals.review.was', { value: before }) })}
    />
  );
}

function choiceOf(value: number | null): string {
  return value === null ? '' : String(value);
}

/**
 * «Как прошёл месяц»: each Life area rated in the month with its change («7 ↑2», «4 ↓1», «6 =»),
 * each Habit's Check-ins in it, the Goals achieved in it and the Goal list steps done in it (left
 * out when none), computed on the device (`reviewSummary`). Left out when there is nothing of these.
 */
function SummarySection({ month }: { month: string }) {
  const { t } = useTranslation();
  const areas = useLifeAreas().load;
  const ratings = useAreaRatings().load;
  const habits = useHabits().load;
  const { load: checkIns, daysByHabit } = useCheckIns();
  const goals = useGoals().load;
  const stepsDoneAt = useGoalStepsDoneAt();

  if (
    areas.status !== 'ready' ||
    ratings.status !== 'ready' ||
    habits.status !== 'ready' ||
    checkIns.status !== 'ready' ||
    goals.status !== 'ready' ||
    stepsDoneAt === undefined
  ) {
    return (
      <GroupedSection header={t('goals.review.summary')}>
        <LoadingRow />
      </GroupedSection>
    );
  }
  const summary = reviewSummary(month, {
    areas: areas.value,
    ratings: ratings.value,
    habits: habits.value,
    checkInDays: daysByHabit,
    goals: goals.value,
    stepsDoneAt,
  });
  const empty =
    summary.ratings.length === 0 &&
    summary.habits.length === 0 &&
    summary.achieved.length === 0 &&
    summary.stepsDone === 0;
  if (empty) return null;
  return (
    <GroupedSection header={t('goals.review.summary')}>
      {summary.ratings.map(({ area, value, change }) => (
        <ListRow
          key={area.id}
          title={area.name}
          value={
            change === null
              ? String(value)
              : t(changeKey(change), { value, change: Math.abs(change) })
          }
        />
      ))}
      {summary.habits.map(({ habit, checkIns: count }) => (
        <ListRow key={habit.id} title={habit.name} value={t('goals.review.checkIns', { count })} />
      ))}
      {summary.achieved.map((goal) => (
        <ListRow key={goal.id} title={goal.name} value={t('goals.review.achieved')} />
      ))}
      {summary.stepsDone > 0 && (
        <ListRow title={t('goals.review.stepsDone', { count: summary.stepsDone })} />
      )}
    </GroupedSection>
  );
}

/** The text of a rating's change: «7 ↑2», «4 ↓1», «6 =». */
function changeKey(change: number) {
  if (change > 0) return 'goals.review.up';
  return change < 0 ? 'goals.review.down' : 'goals.review.same';
}

/**
 * «Что получилось», «Что не получилось» and «Фокус на следующий месяц»: a `TextAreaRow` each, saved
 * on its own when left; read-only in a month other than the current and the previous one, where an
 * answer left empty is not shown.
 */
function AnswersSections({ month }: { month: string }) {
  const { load, answer } = useMonthlyReviews();
  const review =
    load.status === 'ready' ? load.value.find((found) => found.month === month) : undefined;
  const editable = isReviewable(month, new Date());
  return REVIEW_ANSWERS.flatMap((field) => {
    const saved = review?.[field] ?? '';
    if (!editable && saved === '') return [];
    return [
      <AnswerSection
        key={field}
        month={month}
        field={field}
        saved={saved}
        readOnly={!editable}
        answer={answer}
      />,
    ];
  });
}

interface AnswerSectionProps {
  month: string;
  field: ReviewAnswer;
  /** The answer as saved, `''` without one. */
  saved: string;
  readOnly: boolean;
  answer: (month: string, field: ReviewAnswer, text: string) => Promise<string>;
}

function AnswerSection({ month, field, saved, readOnly, answer }: AnswerSectionProps) {
  const { t } = useTranslation();
  const label = t(`goals.review.${field}`);
  const text = useAutoSaveText({
    name: field,
    saved,
    save: useCallback((value: string) => answer(month, field, value), [answer, month, field]),
  });
  return (
    <GroupedSection header={label} messages={autoSaveMessages([text.failure])}>
      <TextAreaRow label={label} {...text.input} readOnly={readOnly} />
    </GroupedSection>
  );
}
