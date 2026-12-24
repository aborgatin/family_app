import * as DropdownMenu from '@radix-ui/react-dropdown-menu';
import { useRef } from 'react';
import { controlClasses } from './controlStyles';
import { Icon } from './Icon';
import { useScopedNavigate } from './linkState';
import { MENU, menuItemClasses } from './menuStyles';

/** One entry of a `NavMenu`: a screen it opens, or an action it runs. */
export type NavMenuItem =
  | {
      /** Already translated. */
      label: string;
      /** The in-app path it opens (with the `LinkStateScope`'s history state). */
      to: string;
    }
  | {
      /** Already translated. */
      label: string;
      /** What picking it does («Скопировать ссылку»). */
      onSelect: () => void;
      /** Red: it deletes something («Удалить»). */
      destructive?: boolean;
    };

interface NavMenuProps {
  /** Already translated: the button's accessible name («Ещё», «Добавить»). */
  label: string;
  /** The button's icon: «⋯» (`more`, the default), or «+» (`add`) for a menu of things to add. */
  icon?: 'more' | 'add';
  /** The entries, in order. With none the button is there but disabled. */
  items: readonly NavMenuItem[];
}

/**
 * «⋯» in a `Page`'s nav bar (its `actions`): an icon button opening a menu of the screen's less
 * used places, or an action such as «Скопировать ссылку» (Radix DropdownMenu, aligned to the
 * button's right edge). With `icon="add"` it is «+», a menu of what can be added on the screen
 * (Settings «Взрослые и дети»). Tap, click, Enter or Space opens it; arrows move, Enter picks, Esc closes
 * and the focus goes back to the button.
 */
export function NavMenu({ label, icon = 'more', items }: NavMenuProps) {
  const navigate = useScopedNavigate();
  const trigger = useRef<HTMLButtonElement>(null);
  return (
    <DropdownMenu.Root modal={false}>
      <DropdownMenu.Trigger
        ref={trigger}
        aria-label={label}
        disabled={items.length === 0}
        className={controlClasses('plain')}
      >
        <Icon name={icon} />
      </DropdownMenu.Trigger>
      <DropdownMenu.Portal>
        <DropdownMenu.Content align="end" sideOffset={4} className={MENU}>
          {items.map((item) => (
            <DropdownMenu.Item
              key={item.label}
              onSelect={() => {
                if ('to' in item) void navigate(item.to);
                else {
                  // Before the menu goes: a sheet the action opens gives the focus back to «⋯».
                  trigger.current?.focus();
                  item.onSelect();
                }
              }}
              className={menuItemClasses(item)}
            >
              {item.label}
            </DropdownMenu.Item>
          ))}
        </DropdownMenu.Content>
      </DropdownMenu.Portal>
    </DropdownMenu.Root>
  );
}
