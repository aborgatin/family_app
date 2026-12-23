import { useRef, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { CONTROL_FOCUS, FIELD_FOCUS } from './fieldFocus';
import { Icon } from './Icon';

interface SearchFieldProps {
  /** Already translated; the field's name, shown while it is empty («Поиск»). */
  label: string;
  value: string;
  onChange: (value: string) => void;
  /** A `FilterChips` under the field, narrowing the same list. */
  filters?: ReactNode;
}

/**
 * An iOS search field over the list it narrows as the Member types: a magnifier, the text, and a ⊗
 * that empties it while there is some and keeps the focus (Esc empties it too). Goes above the
 * list, on the page background, with its `filters` in a row under it.
 */
export function SearchField({ label, value, onChange, filters }: SearchFieldProps) {
  const { t } = useTranslation();
  const field = useRef<HTMLInputElement>(null);
  return (
    <search className="flex flex-col gap-3">
      <span className="relative flex items-center">
        <span className="pointer-events-none absolute left-2.5 flex">
          <Icon name="search" size={18} secondary />
        </span>
        <input
          ref={field}
          type="search"
          aria-label={label}
          placeholder={label}
          value={value}
          autoComplete="off"
          enterKeyHint="search"
          onChange={(event) => {
            onChange(event.target.value);
          }}
          onKeyDown={(event) => {
            if (event.key === 'Escape' && value !== '') {
              event.preventDefault();
              onChange('');
            } else if (event.key === 'Enter') {
              // The list already shows what is typed: only the touch keyboard goes away.
              event.currentTarget.blur();
            }
          }}
          className={
            'w-full appearance-none rounded-xl bg-fill pr-11 pl-9 text-body text-label ' +
            'placeholder:text-secondary-label pointer-coarse:h-11 pointer-fine:h-9 ' +
            `[&::-webkit-search-cancel-button]:hidden ${FIELD_FOCUS}`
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
              'absolute right-0 flex h-full w-11 cursor-pointer items-center justify-center ' +
              `rounded-xl pointer-fine:w-9 ${CONTROL_FOCUS}`
            }
          >
            <Icon name="clear" size={18} secondary />
          </button>
        )}
      </span>
      {filters}
    </search>
  );
}
