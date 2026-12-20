import type { KeyboardEvent } from 'react';
import { FIELD_FOCUS } from './fieldFocus';
import { Icon } from './Icon';

/** A chip above the field that marks what is written («Вопрос к автору»). */
export interface ComposerToggle {
  /** Already translated; the chip's text and name. */
  label: string;
  pressed: boolean;
  onPressedChange: (pressed: boolean) => void;
}

interface ComposerProps {
  /** Already translated; the field's name and what it shows while empty («Комментарий»). */
  label: string;
  /** Already translated; the send button's name («Отправить»). */
  sendLabel: string;
  value: string;
  onChange: (value: string) => void;
  /** The send button, or Cmd/Ctrl+Enter; only while the text is more than spaces. */
  onSend: () => void;
  /** A toggle chip above the field; none when it doesn't apply. */
  toggle?: ComposerToggle;
}

/**
 * Writes a message (a comment in an Idea's Discussion, #192): a rounded field growing with its
 * text, a round send button (an arrow) at its right, disabled while the text is blank, and an
 * optional toggle chip above it. Not on a cell: it goes in a `GroupedSection`'s `below`. Enter
 * starts a new line; Cmd/Ctrl+Enter sends.
 */
export function Composer({ label, sendLabel, value, onChange, onSend, toggle }: ComposerProps) {
  const blank = value.trim() === '';

  function onKeyDown(event: KeyboardEvent<HTMLTextAreaElement>) {
    if (event.key === 'Enter' && (event.metaKey || event.ctrlKey)) {
      event.preventDefault();
      if (!blank) onSend();
    }
  }

  return (
    <div className="flex flex-col items-start gap-2">
      {toggle !== undefined && (
        <button
          type="button"
          aria-pressed={toggle.pressed}
          onClick={() => {
            toggle.onPressedChange(!toggle.pressed);
          }}
          className={
            // Touch: a 32px chip with a 44px target (6px more above and below, invisible).
            'relative rounded-full px-3 py-1 text-footnote font-semibold pointer-coarse:min-h-8 ' +
            'pointer-coarse:before:absolute pointer-coarse:before:inset-x-0 ' +
            'pointer-coarse:before:-inset-y-1.5 ' +
            'focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent ' +
            (toggle.pressed ? 'bg-accent-fill text-on-accent' : 'bg-fill text-label')
          }
        >
          {toggle.label}
        </button>
      )}
      <div className="flex w-full items-end gap-2">
        <textarea
          aria-label={label}
          placeholder={label}
          rows={1}
          value={value}
          onChange={(event) => {
            onChange(event.target.value);
          }}
          onKeyDown={onKeyDown}
          className={
            'block max-h-40 min-h-11 min-w-0 flex-1 resize-none rounded-[1.375rem] bg-cell px-4 ' +
            'py-2.5 text-body text-label [field-sizing:content] placeholder:text-secondary-label ' +
            FIELD_FOCUS
          }
        />
        <button
          type="button"
          aria-label={sendLabel}
          disabled={blank}
          onClick={onSend}
          className={
            'flex size-11 shrink-0 items-center justify-center rounded-full bg-accent-fill ' +
            'text-on-accent disabled:opacity-40 focus-visible:outline-2 ' +
            'focus-visible:outline-offset-2 focus-visible:outline-accent'
          }
        >
          <Icon name="send" />
        </button>
      </div>
    </div>
  );
}
