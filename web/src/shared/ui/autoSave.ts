import { useCallback, useEffect, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { asApiError, errorMessage, fieldErrorMessageKey, NETWORK_UNAVAILABLE } from '@/shared/api';
import type { SectionMessage } from './GroupedSection';

/**
 * Auto-save (docs/design.md "Saving and deleting"): editing something that exists saves itself,
 * text on blur or Enter, a choice on tap. These hooks hold the saving state; the rows show it
 * (`InputRow`, `SegmentedControl`) and the `GroupedSection` footer shows a failure
 * (`messages={autoSaveMessages([…])}`).
 */

/** How long a save runs before the row shows its spinner. */
export const SPINNER_DELAY_MS = 400;

/** What went wrong with a save, shown in the section footer under the row. */
export interface SaveFailure {
  /** The row's `name`. */
  row: string;
  /** Already translated message. */
  message: string;
  /** Tries the same change again; missing when trying again can't help (invalid input). */
  retry?: () => void;
  /** «Повторить», already translated. */
  retryLabel: string;
}

/**
 * The footer lines for the auto-saved rows of one `GroupedSection`: each failure in red, about
 * its row and announced, with «Повторить». Rows that failed for the same reason share one line,
 * and its «Повторить» retries all of them.
 */
export function autoSaveMessages(failures: readonly (SaveFailure | undefined)[]): SectionMessage[] {
  const byMessage = new Map<string, SaveFailure[]>();
  for (const failure of failures) {
    if (failure === undefined) continue;
    byMessage.set(failure.message, [...(byMessage.get(failure.message) ?? []), failure]);
  }
  return [...byMessage].map(([text, same]) => {
    const retries = same.flatMap((failure) => (failure.retry === undefined ? [] : [failure.retry]));
    const label = same[0]?.retryLabel ?? '';
    return {
      text,
      tone: 'error',
      row: same.map((failure) => failure.row),
      announce: true,
      ...(retries.length > 0 && {
        action: {
          label,
          onClick: () => {
            retries.forEach((retry) => {
              retry();
            });
          },
        },
      }),
    };
  });
}

/** Tells a section about a row's failed save, or (`undefined`) that it cleared. */
export type ReportFailure = (row: string, failure: SaveFailure | undefined) => void;

/**
 * The failed saves of a section whose rows each save themselves in their own component: a row
 * passes its failure to `useReportFailure(report, …)`, and the section shows `messages`
 * (`autoSaveMessages` of every failure its rows reported).
 */
export function useRowFailures() {
  const [failures, setFailures] = useState<Record<string, SaveFailure | undefined>>({});
  const report = useCallback<ReportFailure>((row, failure) => {
    setFailures((previous) =>
      previous[row] === failure ? previous : { ...previous, [row]: failure },
    );
  }, []);
  return { messages: autoSaveMessages(Object.values(failures)), report };
}

/**
 * A row's part of `useRowFailures()`: reports its save's `failure` under its `name` whenever it
 * changes, and clears it when the row goes.
 */
export function useReportFailure(
  report: ReportFailure,
  row: string,
  failure: SaveFailure | undefined,
) {
  useEffect(() => {
    report(row, failure);
  }, [report, row, failure]);
  useEffect(
    () => () => {
      report(row, undefined);
    },
    [report, row],
  );
}

interface AutoSaveOptions<T> {
  /** The row's `name` in its `GroupedSection`, which links it to its footer message. */
  name: string;
  /**
   * The value as saved now (e.g. from the local store). When it changes from elsewhere (a pull
   * brought the other Member's change, or the server's copy after a rejected change), the row
   * shows it, unless the Member is editing that row.
   */
  saved: T;
  /** Saves a value; resolves with the value as saved, rejects with an `ApiError`. */
  save: (value: T) => Promise<T>;
}

interface AutoSaveChoiceOptions<T> extends AutoSaveOptions<T> {
  /**
   * Already translated: what the footer says when the server can't be reached, for a choice that
   * saves online only (e.g. «Нужен интернет, чтобы включить»), instead of «Не удалось сохранить».
   */
  offlineMessage?: string;
}

interface AutoSaveTextOptions extends AutoSaveOptions<string> {
  /** An empty (or blank) value isn't sent: the row says «Заполните это поле» instead. */
  required?: boolean;
}

/**
 * A text value that saves itself: spread `input` onto an `InputRow`. Esc puts the saved value
 * back; after a failure the typed text stays and `failure` offers «Повторить». While nothing is typed
 * the field shows a `saved` value that changes, also with the focus in it, so that typing never
 * starts from a text older than the other Member's. A `saved` value that changes after typing began
 * doesn't replace what is typed; typed back to what it started from, the field saves nothing and
 * shows the new one.
 */
export function useAutoSaveText({ name, saved, save, required = false }: AutoSaveTextOptions) {
  const { t } = useTranslation();
  const [draft, setDraftState] = useState(saved);
  const draftRef = useRef(saved);
  const savedRef = useRef(saved);
  /** The saved text the Member's typing starts from: a draft equal to it is untouched. */
  const startRef = useRef(saved);
  const sending = useRef<string>(undefined);
  const { busy, failure, fail, clear, run } = useSaving(name);

  const setDraft = useCallback((value: string) => {
    draftRef.current = value;
    setDraftState(value);
  }, []);

  /** Shows the saved value, from which typing starts again. */
  const follow = useCallback(() => {
    startRef.current = savedRef.current;
    setDraft(savedRef.current);
  }, [setDraft]);

  useEffect(() => {
    savedRef.current = saved;
    if (sending.current !== undefined) return;
    // Untouched since the last save, or typed the same: follow the saved value.
    if (draftRef.current === startRef.current || draftRef.current === saved) follow();
  }, [saved, follow]);

  const commit = useCallback(() => {
    const value = draftRef.current;
    if (value === sending.current) return;
    // While another text is being saved, going back to the one before it is a change to save too.
    if (
      sending.current === undefined &&
      (value === savedRef.current || value === startRef.current)
    ) {
      follow();
      clear();
      return;
    }
    if (required && value.trim() === '') {
      fail(t('errors.field.required'));
      return;
    }
    run({
      send: async () => {
        sending.current = value;
        try {
          return await save(value);
        } finally {
          if (sending.current === value) sending.current = undefined;
        }
      },
      saved: (result) => {
        savedRef.current = result;
        startRef.current = result;
        if (draftRef.current === value) follow();
      },
    });
  }, [clear, fail, follow, required, run, save, t]);

  const revert = useCallback(() => {
    follow();
    clear();
  }, [clear, follow]);

  return {
    failure,
    busy,
    /** Spread onto an `InputRow`. */
    input: { name, value: draft, onChange: setDraft, onCommit: commit, onRevert: revert, busy },
  };
}

/**
 * A choice that saves on tap. While saving it shows the new choice; when the save fails it goes
 * back to the previous one and `failure` offers «Повторить».
 */
export function useAutoSaveChoice<T>({
  name,
  saved,
  save,
  offlineMessage,
}: AutoSaveChoiceOptions<T>) {
  const [value, setValue] = useState(saved);
  const savedRef = useRef(saved);
  const { busy, failure, clear, run } = useSaving(name, offlineMessage);

  useEffect(() => {
    // Showing the last saved choice: follow the saved value.
    const previous = savedRef.current;
    savedRef.current = saved;
    setValue((current) => (current === previous ? saved : current));
  }, [saved]);

  const choose = useCallback(
    (choice: T) => {
      clear();
      run({
        send: () => {
          setValue(choice);
          return save(choice);
        },
        saved: (result) => {
          savedRef.current = result;
          setValue(result);
        },
        failed: () => {
          setValue(savedRef.current);
        },
      });
    },
    [clear, run, save],
  );

  return {
    failure,
    busy,
    /** Spread onto a `SegmentedControl`. */
    control: { name, value, onChange: choose, busy },
  };
}

interface AutoSaveActionOptions {
  /** The control's `name`, which its failure message refers to. */
  name: string;
  /** Does it; rejects with an `ApiError`. */
  save: () => Promise<unknown>;
  /** Already translated: what the failure says when the server can't be reached (online only). */
  offlineMessage?: string;
}

/**
 * A one-tap action that saves at once (a button such as «Включить», not a choice it shows): `run`
 * does it, `busy` after ~400 ms, and `failure` like the other hooks' («Повторить» sends it again).
 */
export function useAutoSaveAction({ name, save, offlineMessage }: AutoSaveActionOptions) {
  const { busy, failure, clear, run } = useSaving(name, offlineMessage);
  const act = useCallback(() => {
    clear();
    run({ send: save, saved: () => undefined });
  }, [clear, run, save]);
  return { run: act, busy, failure };
}

interface Attempt<R> {
  /** Sends the change; called again on «Повторить». */
  send: () => Promise<R>;
  saved: (result: R) => void;
  failed?: () => void;
}

/** The spinner after ~400 ms, and the failure message, shared by both hooks. */
function useSaving(row: string, offlineMessage?: string) {
  const { t } = useTranslation();
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState<SaveFailure>();
  const latest = useRef(0);
  const mounted = useRef(true);

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  const fail = useCallback(
    (message: string, retry?: () => void) => {
      const retryLabel = t('common.retry');
      setFailure(
        retry === undefined ? { row, message, retryLabel } : { row, message, retry, retryLabel },
      );
    },
    [row, t],
  );

  const clear = useCallback(() => {
    setFailure(undefined);
  }, []);

  const run = useCallback(
    <R>({ send, saved, failed }: Attempt<R>) => {
      const retry = () => {
        setFailure(undefined);
        void attempt();
      };
      async function attempt() {
        const number = ++latest.current;
        const timer = setTimeout(() => {
          if (number === latest.current) setBusy(true);
        }, SPINNER_DELAY_MS);
        try {
          const result = await send();
          if (!mounted.current) return;
          setFailure(undefined);
          saved(result);
        } catch (error: unknown) {
          if (!mounted.current) return;
          failed?.();
          const apiError = asApiError(error);
          const field = apiError.fieldErrors[0];
          if (apiError.code === NETWORK_UNAVAILABLE) {
            fail(offlineMessage ?? t('ui.saveFailed'), retry);
          } else if (field !== undefined) {
            // The server finds the value invalid: sending it again won't help.
            fail(t(fieldErrorMessageKey(field.code)));
          } else {
            const message = errorMessage(apiError);
            fail(t(message.key, message.values), retry);
          }
        } finally {
          clearTimeout(timer);
          if (mounted.current && number === latest.current) setBusy(false);
        }
      }
      void attempt();
    },
    [fail, offlineMessage, t],
  );

  return { busy, failure, fail, clear, run };
}
