import { useTranslation } from 'react-i18next';
import { Icon } from './Icon';

/*
 * What a `PictureStrip` and a `PictureViewer` are both made of (their moving: `pictureMoves.ts`).
 */

const ROUND_BUTTON =
  'absolute top-1/2 flex size-9 -translate-y-1/2 cursor-pointer items-center justify-center ' +
  'rounded-full bg-picture-mark text-on-icon hover:opacity-85 active:opacity-70 ' +
  'disabled:invisible pointer-coarse:hidden';

/**
 * A picture whole in its room; while it isn't there, `message` says why. Named by `name`; with an
 * empty one, what is around it has the name.
 */
export function Picture({
  src,
  name,
  message,
}: {
  src: string | null;
  name: string;
  message?: string | undefined;
}) {
  if (src !== null) {
    return <img src={src} alt={name} draggable={false} className="size-full object-contain" />;
  }
  if (name === '') return null;
  if (message === undefined) return <div role="img" aria-label={name} className="size-full" />;
  return (
    <div
      role="group"
      aria-label={name}
      className="flex size-full items-center justify-center px-6 text-center"
    >
      <p className="text-subhead text-secondary-label">{message}</p>
    </div>
  );
}

/**
 * The buttons at both sides, for a fine pointer, each only where there is another picture. Beside
 * the keys, so not stops of their own for Tab, and they leave the focus alone.
 */
export function MoveButtons({
  shown,
  count,
  moveTo,
}: {
  shown: number;
  count: number;
  moveTo: (place: number) => void;
}) {
  const { t } = useTranslation();
  const button = (label: string, to: number, back: boolean) => (
    <button
      type="button"
      tabIndex={-1}
      aria-label={label}
      disabled={to < 0 || to >= count}
      onMouseDown={(event) => {
        event.preventDefault();
      }}
      onClick={() => {
        moveTo(to);
      }}
      className={`${ROUND_BUTTON} ${back ? 'left-2' : 'right-2'}`}
    >
      <Icon name={back ? 'back' : 'chevron'} size={22} />
    </button>
  );
  return (
    <>
      {button(t('ui.pictures.previous'), shown - 1, true)}
      {button(t('ui.pictures.next'), shown + 1, false)}
    </>
  );
}
