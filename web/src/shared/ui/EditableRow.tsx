import {
  useEffect,
  useLayoutEffect,
  useRef,
  useState,
  type FocusEvent,
  type KeyboardEvent,
} from 'react';
import { useTranslation } from 'react-i18next';
import { RouterLink } from './linkState';
import { ActionSheet } from './ActionSheet';
import { controlClasses } from './controlStyles';
import { FIELD_FOCUS } from './fieldFocus';
import { ROW_FRAME, useEditing, useSectionRow } from './GroupedSection';
import { Icon } from './Icon';
import { LinkedText } from './LinkedText';
import { MenuChip, type MenuChipProps } from './MenuChip';
import {
  Caption,
  LEADING_INSET,
  ROW_LAYOUT,
  RowInside,
  TAPPABLE,
  type RowCaptionPart,
  type RowContentProps,
} from './ListRow';
import { RowContextMenu } from './RowContextMenu';
import type { SortableRow } from './SortableList';
import { SwipeToDelete } from './SwipeToDelete';

interface EditableRowProps extends Omit<RowContentProps, 'title'> {
  /** Already translated; also names the row's ⊖ button («Удалить «…»»). */
  title: string;
  /** Opens another screen (chevron), as a `ListRow` with `to`; not in edit mode. */
  to?: string;
  /**
   * Makes only the title a link to another screen, with no chevron: for a row whose `leading` is a
   * control of its own (a Done Item: the toggle unticks, the text opens the Item screen). Not in
   * edit mode, and not with `input`.
   */
  textTo?: string;
  /**
   * The action sheet that asks before deleting: the question, and an optional explanation. Without
   * it (and `onDelete`) the row can't be deleted: no ⊖, swipe or right-click menu (e.g. the
   * Unnamed category, which can only be moved). `action` names what the sheet, the swipe and the
   * right-click menu do when it isn't «Удалить» (an Invite's «Отозвать»).
   */
  confirm?: { title: string; message?: string; action?: string };
  /**
   * With `confirm` and `onDelete`: a tap on the row asks too, for a row that has nothing else to
   * open (an active Invite). Not in edit mode, and not with `to`, `textTo` or `input`.
   */
  askOnTap?: boolean;
  /**
   * A tap on the row does this (opens the `Sheet` that edits it, an Ingredient's). Not in edit
   * mode, and not with `to`, `textTo` or `input`.
   */
  onOpen?: () => void;
  /**
   * Instead of `confirm`: what the row does at once, without asking, as nothing is lost by it («Убрать»
   * a video from this device). Already translated; names ⊖, the swipe and the right-click menu.
   */
  removeLabel?: string;
  /** Deletes, after the action sheet; at once with `removeLabel`. */
  onDelete?: () => void;
  /**
   * From a `SortableList` around the rows (a list that can be reordered, e.g. Child fields): the
   * drag handle shown at the right in edit mode, and what moves the row while dragging.
   */
  sortable?: SortableRow;
  /**
   * Makes the title a text field out of edit mode, for renaming in place: spread `input` of
   * `useAutoSaveText()` and add a translated `label` (the field's accessible name). In edit mode
   * the row shows `title` instead.
   */
  input?: RowInputProps;
  /**
   * With `input`: a grey multi-line secondary line under the title (an Item's Description). While
   * the row is being edited (the focus is in it) it is a text field with `placeholder`; out of it a
   * non-empty value is up to two lines cut with «…», its links opening in a new tab, and tapping it starts
   * editing. Not in edit mode.
   */
  secondary?: RowSecondaryProps;
  /**
   * With `secondary`: a `MenuChip` under the secondary line while the row is being edited (an
   * Item's Category). The row stays edited while its menu is open.
   */
  chip?: Omit<MenuChipProps, 'onOpenChange'>;
  /**
   * With `secondary`: a small text link at the end of the line under the secondary field while the
   * row is being edited, opening the screen with everything about the row (an Item's «Подробнее»).
   * What is typed in the row is saved first.
   */
  details?: { label: string; to: string };
  /**
   * A small grey line under the title and the secondary line, shown in every state of the row:
   * facts about it in a few words (a todo item's Due date, «15 нояб., 15:00»). Its parts are
   * joined by spaces; one with `tone: 'destructive'` is red (an overdue Due date,
   * `data-tone="destructive"`). Empty: no line.
   */
  caption?: readonly RowCaptionPart[];
  /**
   * Points the row out (e.g. an Item added again by name): scrolled into view and tinted with the
   * accent while set (`data-highlighted`), fading back when unset.
   */
  highlighted?: boolean;
}

/** An `EditableRow`'s title as a text field (`useAutoSaveText()`'s `input`, plus a `label`). */
export interface RowInputProps {
  /** Already translated; the field's accessible name (it has no visible label). */
  label: string;
  /** Names the row for the group footer's messages (`SectionMessage.row`). */
  name: string;
  value: string;
  onChange: (value: string) => void;
  /** Called on blur and on Enter. */
  onCommit: () => void;
  /** Esc: put the saved value back. */
  onRevert: () => void;
  busy: boolean;
}

/** An `EditableRow`'s secondary line (`useAutoSaveText()`'s `input`, plus `label`, `placeholder`). */
export interface RowSecondaryProps {
  /** Already translated; the field's accessible name. */
  label: string;
  /** Already translated; shown in the empty field. */
  placeholder: string;
  /** Names the line for the group footer's messages, apart from the title's `name`. */
  name: string;
  value: string;
  onChange: (value: string) => void;
  /** Called on blur. */
  onCommit: () => void;
  /** Esc: put the saved value back. */
  onRevert: () => void;
}

/**
 * A row of an edit-mode list: a `GroupedSection` with `edit`. Deleting it always asks with the
 * action sheet (but `removeLabel`, which loses nothing), and starts from any of:
 * - edit mode: ⊖ at the left (a button, so the keyboard reaches it), and the drag handle at the
 *   right in a `SortableList`;
 * - touch: a swipe left reveals «Удалить» (`SwipeToDelete`), out of edit mode;
 * - fine pointer: right-click → «Удалить» (`RowContextMenu`), out of edit mode.
 */
export function EditableRow({
  title,
  to,
  textTo,
  confirm,
  removeLabel,
  askOnTap = false,
  onOpen,
  onDelete,
  sortable,
  input,
  secondary,
  chip,
  details,
  caption = [],
  highlighted = false,
  ...content
}: EditableRowProps) {
  const { t } = useTranslation();
  const editing = useEditing();
  const [asking, setAsking] = useState(false);
  // The focus is in the row: its secondary line is a text field; `tapped` when the line was
  // tapped, so the field takes the focus.
  const [active, setActive] = useState(false);
  const [tapped, setTapped] = useState(false);
  // The chip's menu is open: the focus is in it, outside the row, and the row is still edited.
  const [choosing, setChoosing] = useState(false);
  const ask = () => {
    if (confirm === undefined) onDelete?.();
    else setAsking(true);
  };
  const row = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (highlighted) row.current?.scrollIntoView({ block: 'nearest', behavior: 'smooth' });
  }, [highlighted]);
  const deletable = (confirm ?? removeLabel) !== undefined && onDelete !== undefined;
  const action = confirm?.action ?? removeLabel ?? t('ui.delete');
  const link = to !== undefined && !editing;
  const tapAsks = askOnTap && deletable && !editing && textTo === undefined && input === undefined;
  const onTap = tapAsks ? ask : editing ? undefined : onOpen;
  const withSecondary = input !== undefined && secondary !== undefined && !editing;
  const captionLine = <Caption parts={caption} />;

  const inside =
    textTo !== undefined && input === undefined && !editing ? (
      <RowInside
        {...content}
        title={
          <RouterLink to={textTo} className={TEXT_LINK}>
            {title}
          </RouterLink>
        }
        below={captionLine}
        field
      />
    ) : input === undefined || editing ? (
      <RowInside title={title} chevron={link} below={captionLine} {...content} />
    ) : (
      <RowInside
        {...content}
        title={<RowInput {...input} muted={content.muted} />}
        below={
          <>
            {withSecondary &&
              (active || choosing ? (
                <SecondaryInput {...secondary} takeFocus={tapped} />
              ) : (
                secondary.value.trim() !== '' && (
                  <SecondaryLine
                    text={secondary.value}
                    onOpen={() => {
                      setTapped(true);
                      setActive(true);
                    }}
                  />
                )
              ))}
            {captionLine}
            {withSecondary && (active || choosing) && (
              <>
                {(chip !== undefined || details !== undefined) && (
                  <span className="flex items-center gap-3">
                    {chip !== undefined && (
                      <span className="flex min-w-0">
                        <MenuChip {...chip} onOpenChange={setChoosing} />
                      </span>
                    )}
                    {details !== undefined && (
                      <span className="mt-1.5 ml-auto flex shrink-0">
                        <RouterLink
                          to={details.to}
                          // The fields keep the focus (Safari gives a clicked link none), so the row
                          // is still being edited, and the link still there, when the click arrives.
                          onMouseDown={(event) => {
                            event.preventDefault();
                          }}
                          // Leaving the row this way fires no blur: save what was typed.
                          onClick={() => {
                            input.onCommit();
                            secondary.onCommit();
                          }}
                          className={controlClasses('plain', 'small')}
                        >
                          {details.label}
                        </RouterLink>
                      </span>
                    )}
                  </span>
                )}
              </>
            )}
          </>
        }
        field
        busy={input.busy || content.busy === true}
      />
    );

  const focusEvents = withSecondary && {
    onFocus: (event: FocusEvent<HTMLDivElement>) => {
      // A link in the line takes the focus on press: editing now would remove it before the click.
      if (event.target instanceof HTMLAnchorElement) return;
      // The leading control (the Done circle) is a control of its own: opening the row on its press
      // would grow the row and move the circle away before the release, so the click would miss.
      if (event.target.closest('[data-row-leading]') !== null) return;
      setActive(true);
    },
    onBlur: (event: FocusEvent<HTMLDivElement>) => {
      if (event.currentTarget.contains(event.relatedTarget)) return;
      setActive(false);
      setTapped(false);
    },
  };

  return (
    <div
      role="listitem"
      ref={(element) => {
        row.current = element;
        sortable?.ref(element);
      }}
      style={sortable?.style}
      data-highlighted={highlighted || undefined}
      className={
        `${ROW_FRAME} flex px-0! not-first:before:z-10 ${HIGHLIGHT} ` +
        (highlighted ? 'after:opacity-100 after:duration-150 ' : '') +
        (content.leading === undefined ? '' : LEADING_INSET) +
        (sortable?.dragging === true ? ' z-20 shadow-lg before:hidden' : '')
      }
    >
      <RowContextMenu
        disabled={editing || !deletable}
        items={[{ label: action, destructive: true, onSelect: ask }]}
      >
        <SwipeToDelete label={action} onDelete={ask} disabled={editing || !deletable}>
          {editing && !deletable && <span aria-hidden className={DELETE_SLOT} />}
          {editing && deletable && (
            <button
              type="button"
              aria-label={
                confirm === undefined
                  ? t('ui.actionRow', { action, title })
                  : t('ui.deleteRow', { title })
              }
              onClick={ask}
              className={
                'flex shrink-0 cursor-pointer items-center pl-4 text-destructive ' +
                'pointer-coarse:min-w-11 focus-visible:outline-2 focus-visible:-outline-offset-2 ' +
                'focus-visible:outline-accent'
              }
            >
              <span className="flex size-5.5 items-center justify-center rounded-full bg-destructive text-on-accent">
                <Icon name="minus" size={16} />
              </span>
            </button>
          )}
          {link ? (
            <RouterLink to={to} className={`${ROW_LAYOUT} ${TAPPABLE} min-w-0 flex-1 px-4`}>
              {inside}
            </RouterLink>
          ) : onTap !== undefined ? (
            <button
              type="button"
              aria-haspopup="dialog"
              onClick={onTap}
              className={`${ROW_LAYOUT} ${TAPPABLE} min-w-0 flex-1 px-4 text-left`}
            >
              {inside}
            </button>
          ) : (
            <div
              className={`${ROW_LAYOUT} min-w-0 flex-1 pr-4 ${editing ? 'pl-3' : 'pl-4'}`}
              {...focusEvents}
            >
              {inside}
              {editing && sortable?.handle}
            </div>
          )}
        </SwipeToDelete>
      </RowContextMenu>
      {deletable && confirm !== undefined && (
        <ActionSheet
          open={asking}
          onOpenChange={setAsking}
          title={confirm.title}
          message={confirm.message}
          actions={[{ label: action, destructive: true, onSelect: onDelete }]}
        />
      )}
    </div>
  );
}

/**
 * A title that is a link (`textTo`): it looks like the title, cut with «…», and its target is the
 * whole height of the row beside the leading control.
 */
const TEXT_LINK =
  '-my-2.5 block cursor-pointer truncate rounded-md py-2.5 text-inherit no-underline ' +
  'pointer-fine:-my-1.5 pointer-fine:py-1.5 active:opacity-50 focus-visible:outline-2 ' +
  'focus-visible:-outline-offset-2 focus-visible:outline-accent';

/** A tint over the whole row (above its swipe layer), shown while `highlighted`. */
const HIGHLIGHT =
  'after:pointer-events-none after:absolute after:inset-0 after:z-10 after:bg-accent/15 ' +
  'after:opacity-0 after:transition-opacity after:duration-700';

/**
 * Where an edit-mode row's ⊖ goes (`pl-4` and a 22px circle, at least 44px wide on touch): left
 * empty on a row that can't be deleted, so its title lines up with the others.
 */
const DELETE_SLOT = 'shrink-0 pl-4 w-[calc(1rem+1.375rem)] pointer-coarse:min-w-11';

/** The title of a row renamed in place: a text field that looks like the title. */
function RowInput({
  label,
  name,
  value,
  onChange,
  onCommit,
  onRevert,
  muted = false,
}: RowInputProps & { muted?: boolean | undefined }) {
  const { describedBy, invalid } = useSectionRow(name);
  const tone = invalid ? 'text-destructive' : muted ? 'text-secondary-label' : 'text-label';

  function onKeyDown(event: KeyboardEvent<HTMLInputElement>) {
    if (event.key === 'Enter') {
      event.preventDefault();
      onCommit();
    } else if (event.key === 'Escape') {
      event.preventDefault();
      onRevert();
    }
  }

  return (
    <input
      type="text"
      name={name}
      aria-label={label}
      value={value}
      onChange={(event) => {
        onChange(event.target.value);
      }}
      onBlur={onCommit}
      onKeyDown={onKeyDown}
      aria-invalid={invalid}
      aria-describedby={describedBy}
      className={
        '-mx-1 block w-[calc(100%+0.5rem)] min-w-0 rounded-md bg-transparent px-1 text-body ' +
        `${FIELD_FOCUS} ` +
        tone
      }
    />
  );
}

/** The secondary line while the row is edited: a grey multi-line field that grows with its text. */
function SecondaryInput({
  label,
  placeholder,
  name,
  value,
  onChange,
  onCommit,
  onRevert,
  takeFocus,
}: RowSecondaryProps & {
  /** The line was tapped: the field takes the focus when it shows, the caret at the end. */
  takeFocus: boolean;
}) {
  const ref = useRef<HTMLTextAreaElement>(null);
  const { describedBy, invalid } = useSectionRow(name);

  useLayoutEffect(() => {
    const field = ref.current;
    if (field === null) return;
    field.style.height = 'auto';
    field.style.height = `${String(field.scrollHeight)}px`;
  }, [value]);

  useLayoutEffect(() => {
    const field = ref.current;
    if (field === null || !takeFocus) return;
    field.focus();
    field.setSelectionRange(field.value.length, field.value.length);
  }, [takeFocus]);

  return (
    <textarea
      ref={ref}
      rows={1}
      name={name}
      aria-label={label}
      aria-invalid={invalid}
      aria-describedby={describedBy}
      placeholder={placeholder}
      value={value}
      onChange={(event) => {
        onChange(event.target.value);
      }}
      onBlur={onCommit}
      onKeyDown={(event) => {
        if (event.key === 'Escape') {
          event.preventDefault();
          onRevert();
        }
      }}
      className={
        '-mx-1 mt-0.5 block w-[calc(100%+0.5rem)] min-w-0 resize-none overflow-hidden rounded-md ' +
        'bg-transparent px-1 text-subhead text-secondary-label placeholder:text-tertiary-label ' +
        FIELD_FOCUS
      }
    />
  );
}

/**
 * The secondary line out of editing: up to two grey lines cut with «…», its links opening in a new tab;
 * a tap beside them starts editing.
 */
function SecondaryLine({ text, onOpen }: { text: string; onOpen: () => void }) {
  return (
    <span
      onClick={onOpen}
      className="mt-0.5 line-clamp-2 cursor-text wrap-anywhere text-subhead text-secondary-label"
    >
      <LinkedText text={text} />
    </span>
  );
}
