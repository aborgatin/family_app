import { useContext } from 'react';
import { createPortal } from 'react-dom';
import { useTranslation } from 'react-i18next';
import { Button } from './Button';
import { CONTROL_FOCUS } from './fieldFocus';
import { Icon } from './Icon';
import { ToastStack } from './toastStack';

interface ToastProps {
  /** Already translated message; nothing is shown while it is `undefined`. */
  message: string | undefined;
  /** Closes it (the ⓧ button). */
  onClose: () => void;
  /** A text button before the ⓧ, e.g. «Отменить»; it doesn't close the message itself. */
  action?: { label: string; onClick: () => void };
  /** `error` (default, in `destructive`) for a failure, `info` (in `label`) for a plain note. */
  tone?: 'error' | 'info';
}

/**
 * A short message about something that happened away from the screen, floating above the bottom
 * of the window, in the 640px column, above another one on show (`AppShell`), until closed: «Не удалось сохранить» after the server
 * rejected a change, or, `info`, what a button just did («Отменить» as its `action`). Announced as
 * an `alert`. design.md "Toast" lists its uses.
 */
export function Toast({ message, onClose, action, tone = 'error' }: ToastProps) {
  const { t } = useTranslation();
  const stack = useContext(ToastStack);
  if (message === undefined || stack === null) return null;
  return createPortal(
    <div
      role="alert"
      className={
        'pointer-events-auto mx-auto flex w-full max-w-160 items-center gap-2 ' +
        'rounded-xl border border-separator bg-cell py-1 pl-4 pr-1 text-subhead shadow-lg ' +
        (tone === 'error' ? 'text-destructive' : 'text-label')
      }
    >
      <span className="min-w-0 flex-1 py-2">{message}</span>
      {action !== undefined && <Button onClick={action.onClick}>{action.label}</Button>}
      <button
        type="button"
        onClick={onClose}
        aria-label={t('common.close')}
        className={
          'inline-flex shrink-0 cursor-pointer items-center justify-center rounded-lg ' +
          'text-secondary-label hover:opacity-70 active:opacity-50 ' +
          `${CONTROL_FOCUS} ` +
          'pointer-coarse:min-h-11 pointer-coarse:min-w-11 pointer-fine:min-h-7 pointer-fine:min-w-7'
        }
      >
        <Icon name="clear" size={20} />
      </button>
    </div>,
    stack,
  );
}
