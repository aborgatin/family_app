import { useId } from 'react';
import { useTranslation } from 'react-i18next';
import { ColorChoice } from './ColorChoice';
import { GroupedSection, ROW_FRAME } from './GroupedSection';
import type { IconName } from './Icon';
import { ICON_COLORS, IconSquare, type IconColor } from './IconSquare';
import { moveFocus } from './radioFocus';
import { Sheet } from './Sheet';

/** An icon square's picture and colour. */
export interface IconValue<T extends IconName = IconName> {
  icon: T;
  color: IconColor;
}

interface IconChoiceProps<T extends IconName> {
  open: boolean;
  /** `false` on «Готово», «Отмена» and Esc: every pick is already saved. */
  onOpenChange: (open: boolean) => void;
  /** The pictures, in order: `label` (already translated) names each one. */
  pictures: readonly { value: T; label: string }[];
  /** The current picture and colour, ringed and checked. */
  value: IconValue<T>;
  /** Each pick, at once: a colour keeps the picture, a picture keeps the colour. */
  onChange: (value: IconValue<T>) => void;
}

/**
 * The sheet «Иконка» (a List icon, ticket #212): the «Цвет» row of the nine icon colours, then the
 * «Значок» grid of the pictures, each an IconSquare in the chosen colour, the current one ringed in
 * `accent`. Each pick saves at once (auto-save), so «Готово» and «Отмена» only close it. The
 * pictures are radios like ColorChoice's: a tap, Space or Enter picks; Tab reaches the grid and
 * the arrow keys (Home, End) move the focus.
 */
export function IconChoice<T extends IconName>({
  open,
  onOpenChange,
  pictures,
  value,
  onChange,
}: IconChoiceProps<T>) {
  const { t } = useTranslation();
  const labelId = `${useId()}-label`;
  const colors = ICON_COLORS.map((color) => ({
    value: color,
    label: t(`ui.iconColors.${color}`),
    color: `var(--color-icon-${color})`,
  }));
  const tabStop = Math.max(
    0,
    pictures.findIndex((picture) => picture.value === value.icon),
  );
  return (
    <Sheet
      open={open}
      onOpenChange={onOpenChange}
      title={t('ui.iconChoice.title')}
      onDone={() => {
        onOpenChange(false);
      }}
    >
      <GroupedSection>
        <ColorChoice
          label={t('ui.iconChoice.color')}
          name="iconColor"
          options={colors}
          value={value.color}
          onChange={(color) => {
            onChange({ icon: value.icon, color });
          }}
        />
        <div
          role="radiogroup"
          aria-labelledby={labelId}
          className={`${ROW_FRAME} pt-2.5 pb-2 pointer-fine:pt-1.5 pointer-fine:pb-1.5`}
        >
          <span id={labelId}>{t('ui.iconChoice.picture')}</span>
          <div className="grid max-w-90 grid-cols-6 gap-y-1 pt-2 pointer-fine:max-w-72">
            {pictures.map((picture, index) => (
              <button
                key={picture.value}
                type="button"
                role="radio"
                aria-checked={picture.value === value.icon}
                aria-label={picture.label}
                tabIndex={index === tabStop ? 0 : -1}
                onClick={() => {
                  onChange({ icon: picture.value, color: value.color });
                }}
                onKeyDown={moveFocus}
                className="group flex cursor-pointer items-center justify-center outline-none pointer-coarse:min-h-11 pointer-fine:min-h-9"
              >
                <span
                  className={
                    'flex rounded-lg pointer-fine:rounded-md ' +
                    'group-aria-checked:outline-2 group-aria-checked:outline-offset-2 ' +
                    'group-aria-checked:outline-accent ' +
                    'group-focus-visible:ring-2 group-focus-visible:ring-accent ' +
                    'group-focus-visible:ring-offset-4 group-focus-visible:ring-offset-cell'
                  }
                >
                  <IconSquare icon={picture.value} color={value.color} />
                </span>
              </button>
            ))}
          </div>
        </div>
      </GroupedSection>
    </Sheet>
  );
}
