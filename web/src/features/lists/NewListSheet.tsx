import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { fieldMessageKey, type FieldMessages } from '@/shared/api';
import {
  GroupedSection,
  IconChoice,
  IconSquare,
  InputRow,
  SegmentedControl,
  Sheet,
  useFooterLines,
} from '@/shared/ui';
import { kindIcon, type ListIcon } from './listIcon';
import { useListIconPictures } from './listIcons';
import {
  CHILD_LIST_KINDS,
  hasVisibility,
  KIND_TEXTS,
  LIST_KINDS,
  type ListDetails,
  type ListKind,
  type Visibility,
  VISIBILITY_CHOICES,
} from './listTypes';

type Field = 'name' | 'kind';

/** The icon button's square while no kind is chosen yet (a Child list's sheet). */
const NO_KIND_ICON: ListIcon = { icon: 'listChecks', color: 'grey' };
const FIELDS: readonly Field[] = ['name', 'kind'];

interface NewListSheetProps {
  /** The new List's id, made once when the sheet opened (S3). */
  id: string;
  /** Saves the List in the local store and the Outbox; resolves at once, offline too. */
  save: (id: string, details: ListDetails) => Promise<unknown>;
  /** Closes the sheet: after «Отмена», Esc, or once saved. */
  onClose: () => void;
  /** Opened on a Child page: the Child the new List is about (a Child list). */
  childId?: string;
  /**
   * Opened from a kind's «Добавить …» row on Home: the new List's kind, so there is no Вид to
   * choose, and the sheet is titled for it («Новый список покупок»).
   */
  kind?: ListKind;
}

/**
 * «Новый список»: Название, Вид (Покупки / TODO / Желания) and Visibility (Личный / Общий,
 * «Общий» unless changed), saved only with «Готово». Visibility is hidden while «Желания» is
 * chosen: a Wish list is always Shared. With `childId` it creates a Child list: Вид is TODO /
 * Желания only and there is no Visibility, since a Child list is always Shared. With `kind` the
 * kind is given and Вид is left out. The button next to Название shows the List icon, the kind's
 * (grey while no kind is chosen) until the Member picks one in IconChoice; only a picked one is
 * sent, so a List created without one keeps showing its kind's.
 */
export function NewListSheet({ id, save, onClose, childId, kind: givenKind }: NewListSheetProps) {
  const { t } = useTranslation();
  const lines = useFooterLines();
  const [name, setName] = useState('');
  const [kind, setKind] = useState<ListKind | undefined>(givenKind);
  const [visibility, setVisibility] = useState<Visibility>('SHARED');
  const [fieldErrors, setFieldErrors] = useState<FieldMessages<Field>>({});
  const pictures = useListIconPictures();
  const [pickedIcon, setPickedIcon] = useState<ListIcon>();
  const [choosingIcon, setChoosingIcon] = useState(false);
  const icon: ListIcon = pickedIcon ?? (kind === undefined ? NO_KIND_ICON : kindIcon(kind));

  async function done() {
    const missing: FieldMessages<Field> = {};
    if (name.trim() === '') missing.name = fieldMessageKey('required');
    if (kind === undefined) missing.kind = fieldMessageKey('required', true);
    setFieldErrors(missing);
    if (kind === undefined || Object.keys(missing).length > 0) return;

    await save(id, {
      name: name.trim(),
      kind,
      visibility: choosesVisibility(kind) ? visibility : 'SHARED',
      ...(childId !== undefined && { childId }),
      ...(pickedIcon !== undefined && { icon: pickedIcon.icon, iconColor: pickedIcon.color }),
    });
    onClose();
  }

  /** Whether Visibility is a choice: never for a Child list or a Wish list. */
  function choosesVisibility(chosen: ListKind | undefined) {
    return childId === undefined && (chosen === undefined || hasVisibility(chosen));
  }

  const kinds = (childId === undefined ? LIST_KINDS : CHILD_LIST_KINDS).map((value) => ({
    value,
    label: t(KIND_TEXTS[value].choice),
  }));
  const visibilities = VISIBILITY_CHOICES.map(({ value, label }) => ({ value, label: t(label) }));

  return (
    <Sheet
      open
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
      title={t(givenKind === undefined ? 'lists.newTitle' : KIND_TEXTS[givenKind].newTitle)}
      onDone={() => void done()}
    >
      <GroupedSection messages={lines.form({ fields: FIELDS, fieldErrors })}>
        <InputRow
          label={t('lists.name')}
          name="name"
          autoComplete="off"
          value={name}
          onChange={setName}
          trailing={
            <button
              type="button"
              aria-label={t('lists.icon.row')}
              onClick={() => {
                setChoosingIcon(true);
              }}
              className="flex shrink-0 cursor-pointer rounded-lg outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 focus-visible:ring-offset-cell pointer-fine:rounded-md"
            >
              <IconSquare {...icon} />
            </button>
          }
        />
        {givenKind === undefined && (
          <SegmentedControl
            label={t('lists.kind.label')}
            name="kind"
            options={kinds}
            value={kind}
            onChange={setKind}
          />
        )}
        {choosesVisibility(kind) && (
          <SegmentedControl
            label={t('lists.visibility.label')}
            labelHidden
            name="visibility"
            options={visibilities}
            value={visibility}
            onChange={setVisibility}
          />
        )}
      </GroupedSection>
      <IconChoice
        open={choosingIcon}
        onOpenChange={setChoosingIcon}
        pictures={pictures}
        value={icon}
        onChange={setPickedIcon}
      />
    </Sheet>
  );
}
