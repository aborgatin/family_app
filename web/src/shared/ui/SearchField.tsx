import { useRef } from 'react';
import { useTranslation } from 'react-i18next';
import { CONTROL_FOCUS, FIELD_FOCUS } from './fieldFocus';
import { Icon } from './Icon';

interface SearchFieldProps {
  /** Already translated; the placeholder and the field's accessible name («Поиск»). */
  label: string;
  value: string;
  onChange: (value: string) => void;
}

/**
 * An iOS search field above a screen's groups: a grey rounded field with a magnifier, and once it
 * has text a ⓧ that empties it and keeps the focus. Esc empties it too. The screen searches as the
 * Member types; there is nothing to submit.
 */
export function SearchField({ label, value, onChange }: SearchFieldProps) {
  const { t } = useTranslation();
  const field = useRef<HTMLInputElement>(null);
  return (
    <div className="relative">
      <span className="pointer-events-none absolute inset-y-0 left-2.5 flex items-center text-secondary-label">
        <Icon name="search" size={18} />
      </span>
      <input
        ref={field}
        type="search"
        aria-label={label}
        placeholder={label}
        autoComplete="off"
        enterKeyHint="search"
        value={value}
        onChange={(event) => {
          onChange(event.target.value);
        }}
        onKeyDown={(event) => {
          if (event.key === 'Escape') {
            event.preventDefault();
            onChange('');
          }
          // The results are already there: Enter («Найти») only puts the phone's keyboard away.
          if (event.key === 'Enter') event.currentTarget.blur();
        }}
        className={
          'block w-full min-w-0 appearance-none rounded-[10px] bg-fill pr-10 pl-9 text-body ' +
          'text-label placeholder:text-secondary-label pointer-coarse:min-h-11 ' +
          'pointer-fine:min-h-8 [&::-webkit-search-cancel-button]:hidden ' +
          FIELD_FOCUS
        }
      />
      {value !== '' && (
        <button
          type="button"
          aria-label={t('ui.clearRow', { label })}
          onClick={() => {
            onChange('');
            field.current?.focus();
          }}
          className={
            'absolute inset-y-0 right-0 flex cursor-pointer items-center justify-center ' +
            `rounded-[10px] text-secondary-label pointer-coarse:w-11 pointer-fine:w-9 ${CONTROL_FOCUS}`
          }
        >
          <Icon name="clear" size={18} />
        </button>
      )}
    </div>
  );
}
