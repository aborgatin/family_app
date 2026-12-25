import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { fieldMessageKey, type FieldMessages } from '@/shared/api';
import { addYears, dayOf } from '@/shared/dates';
import { formatNumber, type Currency } from '@/shared/numbers';
import {
  ConfirmRow,
  DateRow,
  GroupedSection,
  Sections,
  Sheet,
  StepperRow,
  SumRow,
  useFooterLines,
} from '@/shared/ui';
import type { CoursePayment, PaymentDetails } from './courseRows';
import { MOST_LESSONS, parseSum } from './lessonLimits';
import { balanceLine } from './lessonTexts';
import type { ShownCourse } from './useCourses';

type Field = 'sum' | 'paidDay';

interface PaymentSheetProps {
  course: ShownCourse;
  /** The Payment opened from the history; without it the sheet records a new one. */
  payment?: CoursePayment | undefined;
  /** Saves it in the local store and the Outbox; resolves at once, offline too. */
  save: (details: PaymentDetails) => Promise<unknown>;
  /** Deletes the opened Payment, after asking. */
  remove: (id: string) => Promise<unknown>;
  /** Closes the sheet: after «Отмена», Esc, or once saved or deleted. */
  onClose: () => void;
}

/**
 * «Оплата»: how many Lessons were paid for, the sum and the day, filled in from the Course's Package
 * and today, so the usual Payment needs only «Готово»; from the history, from the Payment, with
 * «Удалить оплату». «Сумма» only when the Course has a usual one, or the Payment has one. The line
 * under them says what the count of paid Lessons left becomes.
 */
export function PaymentSheet({ course, payment, save, remove, onClose }: PaymentSheetProps) {
  const { t } = useTranslation();
  const lines = useFooterLines();
  const usual = {
    lessons: course.packageLessons,
    sum: course.packageSum,
    currency: course.packageCurrency,
  };
  const [filledIn] = useState<PaymentDetails>(
    () => payment ?? { ...usual, paidDay: dayOf(new Date()) },
  );
  const [lessons, setLessons] = useState(filledIn.lessons);
  const [sum, setSum] = useState(filledIn.sum === null ? '' : formatNumber(filledIn.sum));
  const [currency, setCurrency] = useState<Currency>(filledIn.currency);
  const [paidDay, setPaidDay] = useState(filledIn.paidDay);
  const [fieldErrors, setFieldErrors] = useState<FieldMessages<Field>>({});

  const { left } = course.lessons;
  // The count has the opened Payment's Lessons already.
  const counted = course.payments.find(({ id }) => id === payment?.id)?.lessons ?? 0;

  async function done() {
    const paidSum = sum.trim() === '' ? null : parseSum(sum);
    const errors: FieldMessages<Field> = {};
    if (paidSum === undefined) errors.sum = 'lessons.sumInvalid';
    if (paidDay === '') errors.paidDay = fieldMessageKey('required');
    else if (paidDay !== payment?.paidDay && !isPayable(paidDay)) {
      errors.paidDay = 'lessons.paidDayInvalid';
    }
    setFieldErrors(errors);
    if (Object.keys(errors).length > 0 || paidSum === undefined) return;

    await save({ lessons, sum: paidSum, currency, paidDay });
    onClose();
  }

  return (
    <Sheet
      open
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
      title={t('lessons.payment')}
      onDone={() => void done()}
    >
      <Sections>
        <GroupedSection
          messages={[
            ...lines.form({ fields: ['sum', 'paidDay'], fieldErrors }),
            { text: balanceLine(t, left, left - counted + lessons) },
          ]}
        >
          <StepperRow
            label={t('lessons.paymentLessons')}
            value={lessons}
            min={1}
            max={MOST_LESSONS}
            onChange={setLessons}
            lessLabel={t('lessons.lessLessons')}
            moreLabel={t('lessons.moreLessons')}
          />
          {(course.packageSum !== null || filledIn.sum !== null) && (
            <SumRow
              label={t('lessons.sum')}
              name="sum"
              value={sum}
              onChange={setSum}
              currency={currency}
              onCurrencyChange={setCurrency}
            />
          )}
          <DateRow
            label={t('lessons.paidDay')}
            name="paidDay"
            value={paidDay}
            onChange={setPaidDay}
          />
        </GroupedSection>
        {payment !== undefined && (
          <GroupedSection>
            <ConfirmRow
              title={t('lessons.deletePayment')}
              confirm={{ title: t('lessons.confirmDeletePayment'), action: t('ui.delete') }}
              onConfirm={() => {
                void remove(payment.id);
                onClose();
              }}
            />
          </GroupedSection>
        )}
      </Sections>
    </Sheet>
  );
}

/** Whether a Payment may be recorded for `day`: from a year ago to today. */
function isPayable(day: string): boolean {
  const today = dayOf(new Date());
  return day <= today && day >= addYears(today, -1);
}
