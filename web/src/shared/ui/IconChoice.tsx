import { useTranslation } from 'react-i18next';
import { ColorChoice } from './ColorChoice';
import { GroupedSection } from './GroupedSection';
import { ICON_COLORS, type IconColor, IconSquare, type IconValue } from './IconSquare';
import { type IconPicture, useIconPictures } from './iconSet';
import { PictureChoice } from './PictureChoice';
import { Sheet } from './Sheet';

/** One pick in IconChoice: a picture or a colour. */
export type IconPick = { icon: IconPicture; color?: never } | { color: IconColor; icon?: never };

interface IconChoiceProps {
  open: boolean;
  /** `false` on «Готово», «Отмена» and Esc: every pick is already saved. */
  onOpenChange: (open: boolean) => void;
  /** The current picture and colour, ringed and checked. */
  value: IconValue<IconPicture>;
  /**
   * Each pick, at once, with only the field picked: a colour keeps the picture, a picture keeps the
   * colour, so the other can stay unchosen (a List's kind's).
   */
  onChange: (pick: IconPick) => void;
}

/**
 * The sheet «Иконка» (of a List or a Folder, ticket #212): the «Цвет» row of the nine icon
 * colours, then the «Значок» grid of the fixed pictures (`iconSet.ts`), each an IconSquare in the
 * chosen colour, the current one ringed in `accent`. Each pick saves at once (auto-save), so «Готово» and «Отмена» only close it. The
 * pictures are a PictureChoice of icon squares: a tap, Space or Enter picks; Tab reaches the grid
 * and the arrow keys (Home, End) move the focus.
 */
export function IconChoice({ open, onOpenChange, value, onChange }: IconChoiceProps) {
  const { t } = useTranslation();
  const pictures = useIconPictures();
  const colors = ICON_COLORS.map((color) => ({
    value: color,
    label: t(`ui.iconColors.${color}`),
    color: `var(--color-icon-${color})`,
  }));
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
            onChange({ color });
          }}
        />
        <PictureChoice
          label={t('ui.iconChoice.picture')}
          name="icon"
          shape="square"
          options={pictures.map((picture) => ({
            ...picture,
            picture: <IconSquare icon={picture.value} color={value.color} />,
          }))}
          value={value.icon}
          onChange={(icon) => {
            onChange({ icon });
          }}
        />
      </GroupedSection>
    </Sheet>
  );
}
