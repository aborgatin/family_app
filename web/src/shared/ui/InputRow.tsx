import { useId, type KeyboardEvent, type ReactNode } from 'react';
import { FIELD_FOCUS } from './fieldFocus';
import { ROW_CLASSES, useSectionRow } from './GroupedSection';
import { Spinner } from './Spinner';

interface InputRowProps {
  /** Already translated; shown inline at the left of the row. */
  label: string;
  /**
   * The label names the field for assistive technology only and the field takes the whole row:
   * for a group whose header already says what the field is («Коротко» on «Новая идея»).
   */
  labelHidden?: boolean;
  /** Names the row for the group footer's messages (`SectionMessage.row`). */
  name: string;
  value: string;
  onChange: (value: string) => void;
  /** Auto-save: called when the field takes the focus, which its saved value then waits out. */
  onEnter?: () => void;
  /**
   * Auto-save (`useAutoSaveText()`): called on blur and on Enter, which then no longer submits a
   * surrounding form.
   */
  onCommit?: () => void;
  /** Esc: put the saved value back. */
  onRevert?: () => void;
  /** Shows the spinner at the right of the row while saving. */
  busy?: boolean;
  type?: 'text' | 'email' | 'password' | 'url';
  autoComplete?: string;
  /**
   * Shown while the field is empty: an example of what to type, already translated, or what holds
   * without anything typed («Видео», a phone's video without a title).
   */
  placeholder?: string;
  /** `decimal`: a number, maybe with a decimal comma; touch keyboards show digits and a comma. */
  inputMode?: 'decimal';
  /** A control at the right of the field, in the row (the new List sheet's icon button). */
  trailing?: ReactNode;
}

/**
 * A text field as a row of a GroupedSection: the label inline at the left, the field filling the
 * rest. Hints and errors about it show in the group footer and are its accessible description.
 */
export function InputRow({
  label,
  labelHidden = false,
  name,
  value,
  onChange,
  onEnter,
  onCommit,
  onRevert,
  busy = false,
  type = 'text',
  autoComplete,
  placeholder,
  inputMode,
  trailing,
}: InputRowProps) {
  const id = useId();
  const { describedBy, invalid } = useSectionRow(name);

  function onKeyDown(event: KeyboardEvent<HTMLInputElement>) {
    if (event.key === 'Enter' && onCommit !== undefined) {
      event.preventDefault();
      onCommit();
    } else if (event.key === 'Escape' && onRevert !== undefined) {
      event.preventDefault();
      onRevert();
    }
  }

  const field = (
    <input
      id={id}
      name={name}
      type={type}
      autoComplete={autoComplete}
      placeholder={placeholder}
      inputMode={inputMode}
      value={value}
      onChange={(event) => {
        onChange(event.target.value);
      }}
      onFocus={onEnter}
      onBlur={onCommit}
      onKeyDown={onKeyDown}
      aria-invalid={invalid}
      aria-describedby={describedBy}
      className={labelHidden ? `${FIELD} col-span-full` : FIELD}
    />
  );

  return (
    <div className={ROW_CLASSES}>
      <label
        htmlFor={id}
        className={
          labelHidden ? 'sr-only' : `py-2.5 wrap-break-word ${invalid ? 'text-destructive' : ''}`
        }
      >
        {label}
      </label>
      {trailing === undefined ? (
        field
      ) : (
        <span
          className={`flex min-w-0 items-center gap-2 self-stretch ${labelHidden ? 'col-span-full' : ''}`}
        >
          {field}
          {trailing}
        </span>
      )}
      {busy && (
        <span className="absolute top-1/2 right-4 -translate-y-1/2">
          <Spinner />
        </span>
      )}
    </div>
  );
}

/** The field: its focus sign is `FIELD_FOCUS`. */
const FIELD =
  'my-1 -ml-1 w-full min-w-0 self-stretch rounded-md bg-transparent px-1 text-body text-label ' +
  'placeholder:text-tertiary-label ' +
  FIELD_FOCUS;
