import * as DropdownMenu from '@radix-ui/react-dropdown-menu';
import { useNavigate } from 'react-router';
import { controlClasses } from './controlStyles';
import { Icon } from './Icon';

/** One entry of a `NavMenu`: a screen it opens, or an action it runs. */
export type NavMenuItem =
  | {
      /** Already translated. */
      label: string;
      /** The in-app path it opens. */
      to: string;
      /** Goes into the history entry it opens (as a `Link`'s `state`). */
      state?: unknown;
    }
  | {
      /** Already translated. */
      label: string;
      /** What picking it does («Скопировать ссылку»). */
      onSelect: () => void;
    };

interface NavMenuProps {
  /** Already translated: the button's accessible name («Ещё»). */
  label: string;
  /** The entries, in order. With none the button is there but disabled. */
  items: readonly NavMenuItem[];
}

/**
 * «⋯» in a `Page`'s nav bar (its `actions`): an icon button opening a menu of the screen's less
 * used places, or an action such as «Скопировать ссылку» (Radix DropdownMenu, aligned to the
 * button's right edge). Tap, click, Enter or Space opens it; arrows move, Enter picks, Esc closes
 * and the focus goes back to the button.
 */
export function NavMenu({ label, items }: NavMenuProps) {
  const navigate = useNavigate();
  return (
    <DropdownMenu.Root modal={false}>
      <DropdownMenu.Trigger
        aria-label={label}
        disabled={items.length === 0}
        className={controlClasses('plain')}
      >
        <Icon name="more" />
      </DropdownMenu.Trigger>
      <DropdownMenu.Portal>
        <DropdownMenu.Content
          align="end"
          sideOffset={4}
          className="z-50 min-w-48 rounded-lg border border-separator bg-cell p-1 text-body shadow-xl"
        >
          {items.map((item) => (
            <DropdownMenu.Item
              key={item.label}
              onSelect={() => {
                if ('to' in item) void navigate(item.to, { state: item.state });
                else item.onSelect();
              }}
              className={
                'flex cursor-pointer items-center rounded-md px-3 py-1.5 text-label outline-none ' +
                'select-none pointer-coarse:min-h-11 data-highlighted:bg-accent ' +
                'data-highlighted:text-on-accent'
              }
            >
              {item.label}
            </DropdownMenu.Item>
          ))}
        </DropdownMenu.Content>
      </DropdownMenu.Portal>
    </DropdownMenu.Root>
  );
}
