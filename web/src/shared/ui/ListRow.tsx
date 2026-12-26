import { Fragment, type ReactNode } from 'react';
import { RouterLink } from './linkState';
import { ROW_FRAME } from './GroupedSection';
import { Icon, type IconName } from './Icon';
import type { NavMenuItem } from './NavMenu';
import { RowContextMenu } from './RowContextMenu';
import { Spinner } from './Spinner';

/** What a row that opens a screen (`to`) may have besides: one of the two, or neither. */
type LinkExtra =
  | {
      /**
       * Instead of `leading`: a control of its own at the left end of the row, outside the row's
       * link (a todo item's `DoneToggle`: it ticks, a tap on the rest opens the Item screen).
       */
      toggle?: ReactNode;
      menu?: never;
    }
  | {
      /**
       * A menu of what can be done with what the row opens (a List's «Настройки», «Закрепить на
       * главной», «Удалить»), next to the row: `RowContextMenu` with a long press. Its `to` entries
       * get the row's `state`. The row keeps the pressed grey while it is open. Empty: none.
       */
      menu?: readonly NavMenuItem[];
      toggle?: never;
    };

type RowAction =
  /**
   * Opens another screen: the row gets a chevron. `state` goes into the history entry it opens
   * (where the screen was opened from).
   */
  | (LinkExtra & {
      to: string;
      state?: unknown;
      href?: never;
      onClick?: never;
      destructive?: never;
      accent?: never;
    })
  /** Opens a page outside the app in a new tab: an accent-coloured row (an Idea's issue link). */
  | {
      href: string;
      to?: never;
      state?: never;
      onClick?: never;
      destructive?: never;
      accent?: never;
      toggle?: never;
      menu?: never;
    }
  /**
   * Does something; `destructive` makes it a red row (e.g. «Выйти», «Удалить …»), `accent` an
   * accent-coloured one that adds something (e.g. «Добавить лекарство»).
   */
  | {
      onClick: () => void;
      destructive?: boolean;
      accent?: boolean;
      to?: never;
      state?: never;
      href?: never;
      toggle?: never;
      menu?: never;
    }
  /** Only shows something: not tappable. */
  | {
      to?: never;
      state?: never;
      href?: never;
      onClick?: never;
      destructive?: never;
      accent?: never;
      toggle?: never;
      menu?: never;
    };

/** What a row shows, the same in a `ListRow` and an `EditableRow`. */
export interface RowContentProps {
  /** Already translated main text. */
  title: ReactNode;
  /**
   * The start of a longer text (a Link's description), under the title and above the subtitle: always
   * one line, cut with «…», its line breaks as spaces.
   */
  excerpt?: string;
  /** A second, smaller line under the title (e.g. an email). */
  subtitle?: ReactNode;
  /**
   * Already translated; read by VoiceOver after the title but not shown: what a picture in the
   * row says (a List's Visibility badge, «Личный»).
   */
  spokenText?: string;
  /**
   * Shows the whole subtitle instead of cutting it with «…»: for text the user may need to read or
   * select in full. `'anywhere'` wraps at any character (a link to copy by hand); `'words'` wraps
   * between words, breaking a word only when it is longer than the line (an Announcement's text).
   */
  wrapSubtitle?: 'anywhere' | 'words';
  /**
   * Shows the whole title, wrapped between words, instead of cutting it with «…»: for a line made
   * of several parts that all count (an Illness event, «22:00 · Ибупрофен 20 мг/мл — 5 мл · 38,5 °C»).
   * `'twoLines'` wraps it too, but cuts it with «…» at the end of the second line: for a name that
   * may be long and is shown whole on the screen the row opens (a Course).
   */
  wrapTitle?: boolean | 'twoLines';
  /**
   * Before the text: an `Initials`, a colour dot. Centred in a slot as wide as an `Initials`, so the
   * texts and the hairlines between rows line up.
   */
  leading?: ReactNode;
  /** Right-aligned value in secondary colour (before the chevron, if any). */
  value?: ReactNode;
  /** Shows the spinner on the right. */
  busy?: boolean;
  /** The title in the secondary colour: something set aside, e.g. a Done Item. */
  muted?: boolean;
  /** `Badge`s in a line of their own under the subtitle (an Idea's «Обсуждаем»). */
  badges?: ReactNode;
}

/** One part of a row's `caption`. */
export interface RowCaptionPart {
  /** Already translated. */
  text: string;
  /** Red: something that needs attention (overdue). */
  tone?: 'destructive';
}

/**
 * Orange (`attention`): something is near; red (`danger`): it has happened (a debt); green
 * (`positive`): it is settled (a paid Lesson).
 */
type ValueTone = 'attention' | 'danger' | 'positive';

type ListRowProps = RowAction &
  RowContentProps & {
    disabled?: boolean;
    /** Colours `value`; without it the value is grey. The words must say it too, not the colour alone. */
    valueTone?: ValueTone;
    /**
     * With `onClick`: a link of its own at the right end of the row, outside the row's button
     * (an Illness event's paperclip, which opens its Document). `label` names it (already
     * translated), `icon` is what it shows, `state` goes into the history entry it opens. `null`:
     * none now, but one may come while the row is on the screen, so a tap under way isn't lost.
     */
    accessory?: { to: string; label: string; icon: IconName; state?: unknown } | null;
    /** A small grey line under the title, as an `EditableRow`'s: its Due date, red once overdue. */
    caption?: readonly RowCaptionPart[];
  };

/**
 * A row of a `GroupedSection` that shows something, opens a screen (`to`, chevron), opens a page
 * outside the app in a new tab (`href`) or does something (`onClick`, optionally `destructive`, optionally with an `accessory` link). Touch: at
 * least 44px tall, grey while pressed; fine pointer: tighter, hover tint.
 */
export function ListRow({
  title,
  excerpt,
  subtitle,
  spokenText,
  wrapSubtitle,
  wrapTitle,
  leading,
  value,
  valueTone,
  busy = false,
  muted,
  badges,
  disabled,
  accessory,
  toggle,
  caption = [],
  menu,
  ...action
}: ListRowProps) {
  const inside = (
    <RowInside
      title={title}
      excerpt={excerpt}
      subtitle={subtitle}
      spokenText={spokenText}
      wrapSubtitle={wrapSubtitle}
      wrapTitle={wrapTitle}
      leading={leading}
      value={value}
      valueTone={valueTone}
      busy={busy}
      muted={muted}
      badges={badges}
      tone={
        action.destructive === true
          ? 'destructive'
          : action.accent === true || action.href !== undefined
            ? 'accent'
            : 'label'
      }
      chevron={action.to !== undefined}
      below={<Caption parts={caption} />}
    />
  );

  const inset = leading === undefined ? '' : LEADING_INSET;
  const ROW = `${ROW_FRAME} ${ROW_LAYOUT} ${inset}`;

  if (action.to !== undefined && toggle !== undefined) {
    // Two controls side by side in one cell: the toggle, then the row's link.
    return (
      <div className={`${ROW_FRAME} flex items-stretch px-0! ${LEADING_INSET}`}>
        {/* As wide as a leading picture, so the texts line up with rows that have one; the toggle's
            larger touch target overhangs it evenly, above the link's edge. */}
        <span className="relative z-10 ml-4 flex w-8 shrink-0 items-center justify-center pointer-fine:w-7">
          {toggle}
        </span>
        <RouterLink
          to={action.to}
          state={action.state}
          className={`${ROW_LAYOUT} ${TAPPABLE} min-w-0 flex-1 pr-4 pl-3`}
        >
          {inside}
        </RouterLink>
      </div>
    );
  }
  if (action.to !== undefined) {
    const link = (
      <RouterLink
        to={action.to}
        state={action.state}
        className={`${ROW} ${TAPPABLE} data-[state=open]:bg-cell-pressed`}
      >
        {inside}
      </RouterLink>
    );
    return menu === undefined ? (
      link
    ) : (
      <RowContextMenu items={menu} state={action.state} longPress>
        {link}
      </RowContextMenu>
    );
  }
  if (action.href !== undefined) {
    return (
      <a
        href={action.href}
        target="_blank"
        rel="noopener noreferrer"
        className={`${ROW} ${TAPPABLE}`}
      >
        {inside}
      </a>
    );
  }
  if (action.onClick !== undefined && accessory !== undefined) {
    // Two controls side by side in one cell: the row's button, then the accessory's link, if any.
    // The button stays the same element when the link comes or goes.
    return (
      <div className={`${ROW_FRAME} flex items-stretch ${inset}`}>
        <button
          type="button"
          disabled={disabled}
          onClick={action.onClick}
          className={`${ROW_LAYOUT} ${TAPPABLE} -ml-4 min-w-0 flex-1 pl-4 ${accessory === null ? '-mr-4 pr-4' : ''} text-left disabled:cursor-default disabled:opacity-40`}
        >
          {inside}
        </button>
        {accessory !== null && (
          <RouterLink
            to={accessory.to}
            state={accessory.state}
            aria-label={accessory.label}
            className={`${TAPPABLE} -mr-4 flex min-w-11 shrink-0 items-center justify-center px-3 text-body no-underline pointer-fine:min-w-9`}
          >
            <Icon name={accessory.icon} size={20} secondary />
          </RouterLink>
        )}
      </div>
    );
  }
  if (action.onClick !== undefined) {
    return (
      <button
        type="button"
        disabled={disabled}
        onClick={action.onClick}
        className={`${ROW} ${TAPPABLE} text-left disabled:cursor-default disabled:opacity-40`}
      >
        {inside}
      </button>
    );
  }
  return <div className={ROW}>{inside}</div>;
}

/** Inside a row's frame: the leading slot, the text, the value and trailing marks in a line. */
export const ROW_LAYOUT = 'flex items-center gap-3 text-body text-label no-underline';

/**
 * With `leading`, the hairline above the row starts at the text: past the 32px (28px) slot and
 * the gap. A `RowPicture` is wider: 40px.
 */
export const LEADING_INSET =
  '[--separator-inset:3.75rem] pointer-fine:[--separator-inset:3.5rem] ' +
  'has-data-row-picture:[--separator-inset:4.25rem]';

export const TAPPABLE =
  'cursor-pointer select-none transition-colors duration-100 hover:bg-cell-pressed/50 ' +
  'active:bg-cell-pressed focus-visible:outline-2 focus-visible:-outline-offset-2 ' +
  'focus-visible:outline-accent';

const TONES = { label: '', destructive: 'text-destructive', accent: 'text-accent' };

const VALUE_TONES = {
  attention: 'text-attention',
  danger: 'text-destructive',
  positive: 'text-positive',
};

/** The parts of a row in their order; `chevron` for a row that opens another screen. */
export function RowInside({
  title,
  excerpt,
  subtitle,
  spokenText,
  wrapSubtitle,
  wrapTitle = false,
  leading,
  value,
  valueTone,
  busy = false,
  muted = false,
  badges,
  tone = 'label',
  chevron = false,
  field = false,
  below,
}: RowContentProps & {
  tone?: keyof typeof TONES;
  valueTone?: ValueTone;
  chevron?: boolean;
  /** The title is a text field: it scrolls its own text, and its focus outline mustn't be cut. */
  field?: boolean;
  /** Under the title, as is (an `EditableRow`'s secondary line). */
  below?: ReactNode;
}) {
  return (
    <>
      {leading !== undefined && (
        <span
          data-row-leading
          className="flex min-w-8 shrink-0 justify-center pointer-fine:min-w-7"
        >
          {leading}
        </span>
      )}
      <span
        className={`min-w-0 flex-1 py-2.5 pointer-fine:py-1.5 ${muted ? 'text-secondary-label' : TONES[tone]}`}
      >
        <span className={field ? 'block' : titleWrap(wrapTitle)}>
          {title}
          {spokenText !== undefined && <span className="sr-only">, {spokenText}</span>}
        </span>
        {below}
        {excerpt !== undefined && (
          <span className="block truncate text-subhead text-secondary-label">{excerpt}</span>
        )}
        {subtitle !== undefined && (
          <span className={`block text-subhead text-secondary-label ${subtitleWrap(wrapSubtitle)}`}>
            {subtitle}
          </span>
        )}
        {badges !== undefined && <span className="mt-1 flex flex-wrap gap-1">{badges}</span>}
      </span>
      {value !== undefined && (
        <span
          className={`shrink-0 truncate ${valueTone === undefined ? 'text-secondary-label' : VALUE_TONES[valueTone]}`}
        >
          {value}
        </span>
      )}
      {busy && <Spinner />}
      {chevron && (
        <span className="flex shrink-0 text-tertiary-label">
          <Icon name="chevron" size={18} />
        </span>
      )}
    </>
  );
}

/** How a title wraps (`RowContentProps.wrapTitle`). */
function titleWrap(wrapTitle: NonNullable<RowContentProps['wrapTitle']>): string {
  if (wrapTitle === 'twoLines') return 'line-clamp-2 wrap-break-word';
  return wrapTitle ? 'block wrap-break-word' : 'block truncate';
}

/** The `caption` line: small and grey, its `destructive` parts red; nothing without parts. */
export function Caption({ parts }: { parts: readonly RowCaptionPart[] }) {
  if (parts.length === 0) return null;
  return (
    <span className="mt-0.5 block truncate text-footnote text-secondary-label">
      {parts.map((part, index) => (
        <Fragment key={index}>
          {index > 0 && ' '}
          <span
            data-tone={part.tone}
            className={part.tone === 'destructive' ? 'text-destructive' : undefined}
          >
            {part.text}
          </span>
        </Fragment>
      ))}
    </span>
  );
}

/** The subtitle's wrapping classes for `wrapSubtitle`. */
function subtitleWrap(wrap: RowContentProps['wrapSubtitle']): string {
  switch (wrap) {
    case 'words':
      return 'wrap-break-word select-text';
    case 'anywhere':
      return 'break-all select-text';
    case undefined:
      return 'truncate';
  }
}
