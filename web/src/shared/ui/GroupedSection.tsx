import { Children, createContext, use, useId, type KeyboardEvent, type ReactNode } from 'react';
import { Button } from './Button';
import { EditButton, type EditMode } from './EditButton';
import { FIELD_FOCUS } from './fieldFocus';
import { Link } from './Link';
import { SectionHeading } from './SectionHeading';
import { IN_EDIT_MODE } from './swipeAreas';

/** One line in a group's footer. */
export interface SectionMessage {
  /** Already translated. */
  text: string;
  /** `error` is red; `hint` (the default) is quiet. */
  tone?: 'hint' | 'error';
  /**
   * The `name` of the row (or rows) it is about: those rows are described by it (and marked
   * invalid by an error). Without it the line is about the whole group, and an error is announced
   * (`alert`).
   */
  row?: string | readonly string[];
  /**
   * Announce it: an error about a row as an `alert` (e.g. a save that failed after blur), a hint
   * as a `status` (e.g. «Пароль изменён» after coming back from the password screen).
   */
  announce?: boolean;
  /** A small text button after the text, e.g. «Повторить». */
  action?: { label: string; onClick: () => void };
}

/**
 * A footer line that is a small text link alone, to another screen, e.g. «Подключить ассистента»:
 * its text lines up with the lines above.
 */
export interface SectionLink {
  link: { label: string; to: string };
}

/** A header being typed: the title of a group that is being created (e.g. a new Category). */
export interface SectionHeaderField {
  /** Already translated; the placeholder, and the field's and the group's accessible name. */
  label: string;
  value: string;
  onChange: (value: string) => void;
  /** Enter, or leaving the field. */
  onCommit: () => void;
  /** Esc. */
  onCancel: () => void;
}

interface GroupedSectionProps {
  /** Already translated; shown in small capitals above the group, and names it (a region). */
  header?: string;
  /**
   * Instead of `header`: a text field in its place, focused when it appears, for a group whose
   * title is being written. It names the group by its `label`.
   */
  headerField?: SectionHeaderField;
  /**
   * Already translated; names an untitled group (no `header`) for assistive technology only, so
   * it is still a region: e.g. the Unnamed category, which shows no title.
   */
  label?: string;
  /** The footer's lines, top to bottom; `false` and `undefined` entries are skipped. */
  messages?: readonly (SectionMessage | SectionLink | false | undefined)[];
  /**
   * Makes the rows an edit-mode list (`EditableRow`s): «Изменить» / «Готово» in the header turns
   * edit mode on and off. An untitled group (`label`) shows the button alone, where a header would
   * be. `inNavBar`: the screen's nav bar has the button (`EditButton`), the header none.
   * `'always'`: edit mode is always on, with no button, for a list that is only there to be
   * edited (the screen «Главный экран»).
   */
  edit?: (EditMode & { inNavBar?: boolean }) | 'always';
  /**
   * A small text button at the right of the header, before «Изменить» (e.g. «Очистить»). Needs a
   * `header`. `expanded`: it shows or hides the group's rows (`aria-expanded`).
   */
  action?: { label: string; onClick: () => void; expanded?: boolean };
  /** Small icon `Button`s and `Link`s at the right of the header, after `action`. Needs a `header`. */
  controls?: ReactNode;
  /**
   * Rows after an edit-mode list's rows, on the same cell but not part of the list (e.g.
   * «Добавить ребёнка»).
   */
  after?: ReactNode;
  /**
   * Content under the cell and above the footer, not on the cell (a `Composer` under a
   * Discussion's comments).
   */
  below?: ReactNode;
  children?: ReactNode;
}

const EditContext = createContext(false);

/** Whether the `GroupedSection` around a row is in edit mode. */
export function useEditing() {
  return use(EditContext);
}

interface SectionRows {
  /** Ids of the footer lines about a row, for its `aria-describedby`. */
  describedBy: (row: string) => string | undefined;
  invalid: (row: string) => boolean;
}

const SectionContext = createContext<SectionRows>({
  describedBy: () => undefined,
  invalid: () => false,
});

/** How a row inside a GroupedSection finds the footer lines about it. */
export function useSectionRow(row: string) {
  const section = use(SectionContext);
  return { describedBy: section.describedBy(row), invalid: section.invalid(row) };
}

/** An error about the whole group, or one to announce, is an `alert`; an announced hint a `status`. */
function lineRole(message: SectionMessage) {
  if (message.tone === 'error') {
    return message.row === undefined || message.announce === true ? 'alert' : undefined;
  }
  return message.announce === true ? 'status' : undefined;
}

function isAbout(message: SectionMessage, row: string) {
  return typeof message.row === 'string' ? message.row === row : message.row?.includes(row);
}

/**
 * A grouped inset list as in the iPhone Settings app: an optional header, the rows on one rounded
 * cell with hairlines between them, and a footer for hints and errors. The rows share a
 * two-column grid, so inline labels line up and the values start at the same edge.
 */
export function GroupedSection({
  header,
  headerField,
  label,
  messages = [],
  edit,
  action,
  controls,
  after,
  below,
  children,
}: GroupedSectionProps) {
  const id = useId();
  const headerId = `${id}-header`;
  const lines = messages
    .filter((message) => message !== false && message !== undefined)
    .map((message, index) => ({ ...message, id: `${id}-${String(index)}` }));
  const texts = lines.filter((line) => 'text' in line);

  const rows: SectionRows = {
    describedBy: (row) => {
      const ids = texts.filter((line) => isAbout(line, row)).map((line) => line.id);
      return ids.length === 0 ? undefined : ids.join(' ');
    },
    invalid: (row) => texts.some((line) => isAbout(line, row) && line.tone === 'error'),
  };

  const editInHeader = edit !== undefined && edit !== 'always' && edit.inNavBar !== true;
  return (
    <section
      aria-labelledby={header === undefined ? undefined : headerId}
      aria-label={header === undefined ? (headerField?.label ?? label) : undefined}
      {...(edit !== 'always' && edit?.editing === true && IN_EDIT_MODE)}
    >
      {headerField !== undefined && <HeaderField {...headerField} />}
      {(header !== undefined || editInHeader) && (
        <div className="flex items-end justify-between gap-2 px-4 pb-1.5">
          {header === undefined ? (
            <span />
          ) : (
            <SectionHeading id={headerId}>{header}</SectionHeading>
          )}
          {(action !== undefined || controls !== undefined || editInHeader) && (
            <div className="flex gap-4">
              {action !== undefined && (
                <Button
                  size="small"
                  onClick={action.onClick}
                  {...(action.expanded !== undefined && { expanded: action.expanded })}
                >
                  {action.label}
                </Button>
              )}
              {controls}
              {editInHeader && (
                <EditButton
                  size="small"
                  editing={edit.editing}
                  onEditingChange={edit.onEditingChange}
                />
              )}
            </div>
          )}
        </div>
      )}
      {(hasRows(children) || hasRows(after)) && (
        <div className="grid grid-cols-[fit-content(50%)_minmax(0,1fr)] gap-x-4 overflow-hidden rounded-xl bg-cell">
          <EditContext value={edit === 'always' || edit?.editing === true}>
            <SectionContext value={rows}>
              {edit === undefined
                ? children
                : hasRows(children) && (
                    <div
                      role="list"
                      aria-labelledby={header === undefined ? undefined : headerId}
                      aria-label={header === undefined ? label : undefined}
                      className="col-span-full grid grid-cols-subgrid"
                    >
                      {children}
                    </div>
                  )}
              {after}
            </SectionContext>
          </EditContext>
        </div>
      )}
      {below !== undefined && <div className="pt-2">{below}</div>}
      {lines.length > 0 && (
        <div className="flex flex-col gap-1 px-4 pt-1.5 text-footnote">
          {lines.map((line) =>
            'link' in line ? (
              <p key={line.id}>
                {/* Alone on its line: its text, not its padding, lines up with the lines above. */}
                <span className="-ml-1">
                  <Link size="small" to={line.link.to}>
                    {line.link.label}
                  </Link>
                </span>
              </p>
            ) : (
              <p
                key={line.id}
                className={line.tone === 'error' ? 'text-destructive' : 'text-secondary-label'}
              >
                <span id={line.id} role={lineRole(line)}>
                  {line.text}
                </span>
                {line.action !== undefined && (
                  <>
                    {' '}
                    <Button size="small" onClick={line.action.onClick}>
                      {line.action.label}
                    </Button>
                  </>
                )}
              </p>
            ),
          )}
        </div>
      )}
    </section>
  );
}

/** A header being typed: the header's look, as a text field that starts focused. */
function HeaderField({ label, value, onChange, onCommit, onCancel }: SectionHeaderField) {
  function onKeyDown(event: KeyboardEvent<HTMLInputElement>) {
    if (event.key === 'Enter') {
      event.preventDefault();
      onCommit();
    } else if (event.key === 'Escape') {
      event.preventDefault();
      onCancel();
    }
  }

  return (
    <div className="px-4 pb-1.5">
      <input
        type="text"
        aria-label={label}
        placeholder={label}
        autoComplete="off"
        enterKeyHint="next"
        // The Member has just asked for this group: typing its title is the next thing to do.
        autoFocus
        value={value}
        onChange={(event) => {
          onChange(event.target.value);
        }}
        onBlur={onCommit}
        onKeyDown={onKeyDown}
        className={
          '-mx-1 block w-[calc(100%+0.5rem)] min-w-0 rounded-md bg-transparent px-1 text-footnote ' +
          'text-secondary-label uppercase placeholder:text-tertiary-label placeholder:normal-case ' +
          FIELD_FOCUS
        }
      />
    </div>
  );
}

function hasRows(rows: ReactNode) {
  return Children.toArray(rows).length > 0;
}

/**
 * The inset hairline above every row but the first, for `ROW_FRAME` and for a block of rows that
 * is itself one row of the group (an `AddRow` with its suggestions). Needs `relative`.
 */
export const ROW_SEPARATOR =
  'not-first:before:absolute not-first:before:top-0 not-first:before:right-0 ' +
  'not-first:before:left-[var(--separator-inset,1rem)] not-first:before:h-px not-first:before:scale-y-50 ' +
  'not-first:before:bg-separator';

/**
 * A row's frame in a GroupedSection, for rows not laid out on the label/value grid (`ListRow`):
 * both grid columns, an inset hairline above every row but the first, and the row height (44px on
 * touch, tighter with a fine pointer). A row can move its hairline's start with
 * `--separator-inset` (a `ListRow` with `leading` starts it at the text, as iOS does).
 */
export const ROW_FRAME =
  'relative col-span-full px-4 pointer-coarse:min-h-11 pointer-fine:min-h-9 ' + ROW_SEPARATOR;

/** The frame of a row on the label/value grid (`InputRow`, `SegmentedControl`). */
export const ROW_CLASSES = `${ROW_FRAME} grid grid-cols-subgrid items-center`;
