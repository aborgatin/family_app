import { useState } from 'react';
import { ActionSheet } from './ActionSheet';
import { ROW_FRAME } from './GroupedSection';

/** One step of a `StatusSteps`. */
export interface StatusStep<T extends string> {
  value: T;
  /** Already translated («Обсуждаем»); the step's accessible name. */
  label: string;
}

interface StatusStepsProps<T extends string> {
  /** Already translated; names the group of steps («Статус»). */
  label: string;
  /** In order, left to right. */
  steps: readonly StatusStep<T>[];
  /** The current step. */
  value: T;
  /**
   * The question a tap on another step asks first: its `title` («Перевести в «В работе»?»), its
   * `action` («Перевести») and an optional red `alternative`, a value that isn't a step of its own
   * (on «Готово»: «Не будем»).
   */
  confirm: (step: StatusStep<T>) => {
    title: string;
    action: string;
    alternative?: StatusStep<T>;
  };
  /** Called with the step the Member confirmed, or the alternative they chose. */
  onChange: (value: T) => void;
}

/**
 * Where something stands, as a row of steps (spec #189, ticket #194): a dot for each, joined by
 * lines, its label under it. The steps up to the current one are in the accent colour, the
 * current one bold. A tap on another step asks through an `ActionSheet` and moves there only after
 * its action; the sheet may offer a red alternative instead (declining an Idea, #192). A row of its own in a `GroupedSection`; a group of buttons, the current one
 * `aria-current="step"`.
 */
export function StatusSteps<T extends string>({
  label,
  steps,
  value,
  confirm,
  onChange,
}: StatusStepsProps<T>) {
  const [asking, setAsking] = useState<StatusStep<T>>();
  const current = steps.findIndex((step) => step.value === value);
  const question = asking === undefined ? undefined : confirm(asking);
  const alternative = question?.alternative;
  return (
    <div className={`${ROW_FRAME} py-2`}>
      <div role="group" aria-label={label} className="grid auto-cols-fr grid-flow-col">
        {steps.map((step, index) => {
          const isCurrent = index === current;
          return (
            <button
              key={step.value}
              type="button"
              aria-current={isCurrent ? 'step' : undefined}
              onClick={() => {
                if (!isCurrent) setAsking(step);
              }}
              className={
                'relative flex min-w-0 flex-col items-center gap-1.5 pt-1 pb-0.5 ' +
                'pointer-coarse:min-h-11 focus-visible:outline-2 focus-visible:-outline-offset-2 ' +
                'focus-visible:outline-accent ' +
                (isCurrent ? 'cursor-default' : 'cursor-pointer')
              }
            >
              <span aria-hidden="true" className="relative flex h-4 w-full justify-center">
                {index > 0 && (
                  <span
                    className={`absolute top-1/2 right-1/2 left-0 h-0.5 -translate-y-1/2 ${index <= current ? 'bg-accent' : 'bg-separator'}`}
                  />
                )}
                {index < steps.length - 1 && (
                  <span
                    className={`absolute top-1/2 right-0 left-1/2 h-0.5 -translate-y-1/2 ${index < current ? 'bg-accent' : 'bg-separator'}`}
                  />
                )}
                <span
                  className={
                    'relative z-1 m-auto rounded-full ' +
                    (isCurrent
                      ? 'size-4 bg-accent ring-4 ring-accent/25'
                      : index < current
                        ? 'size-3 bg-accent'
                        : 'size-3 border-2 border-secondary-label bg-cell')
                  }
                />
              </span>
              <span
                className={`text-footnote whitespace-nowrap ${isCurrent ? 'font-semibold text-label' : 'text-secondary-label'}`}
              >
                {step.label}
              </span>
            </button>
          );
        })}
      </div>
      <ActionSheet
        open={question !== undefined}
        onOpenChange={(open) => {
          if (!open) setAsking(undefined);
        }}
        title={question?.title ?? ''}
        actions={
          asking === undefined || question === undefined
            ? []
            : [
                {
                  label: question.action,
                  onSelect: () => {
                    onChange(asking.value);
                  },
                },
                ...(alternative === undefined
                  ? []
                  : [
                      {
                        label: alternative.label,
                        destructive: true,
                        onSelect: () => {
                          onChange(alternative.value);
                        },
                      },
                    ]),
              ]
        }
      />
    </div>
  );
}
