import type { ParseKeys } from 'i18next';

// The shapes of Lists and Items. They are read from the local store and written through the
// Outbox by `useLists()` and `useItems()` only (S4); there are no REST calls for them.

/** A List's kind (GLOSSARY: Shopping list, Todo list, Wish list); fixed once created. */
export type ListKind = 'SHOPPING' | 'TODO' | 'WISH';

/** Private (only the Owner sees it) or Shared (every Member does). A Wish list is always Shared. */
export type Visibility = 'PRIVATE' | 'SHARED';

/** A List as the local store keeps it (the fields the sync pull sends). */
export interface List {
  id: string;
  name: string;
  kind: ListKind;
  visibility: Visibility;
  /**
   * The Unnamed category's place among the Categories (a Shopping list's): ordered with their
   * positions. Absent on a row pulled before Categories existed: 0.
   */
  unnamedCategoryPosition?: number;
  /** The Owner's Member id. Set by the server: absent until the pull after creating the List. */
  ownerId?: string;
  /** ISO-8601. Set by the server: absent until the pull after creating the List. */
  createdAt?: string;
  /**
   * The Child a Child list is about, set when it is created, for good; none (`null`, or absent on
   * a row pulled before Child lists existed) for every other List.
   */
  childId?: string | null;
  /**
   * The Goal a Goal list holds the steps of (spec #151), set when it is created with its Goal, for
   * good; none (`null`, or absent on a row pulled before Goal lists existed) for every other List.
   * A Goal list is a Private Todo list that opens as its Goal page, with no name of its own.
   */
  goalId?: string | null;
  /**
   * Hide done (ticket #93): a Todo list's Done items marked Done up to this moment (ISO-8601, the
   * server's clock) are hidden from «Выполнено». None (`null`, or absent on a row pulled before it
   * existed) until a Member presses «Скрыть».
   */
  doneHiddenAt?: string | null;
  /**
   * When «Скрыть» was pressed on this device (ms), kept only until the server's copy with its
   * `doneHiddenAt` arrives; never sent (the server stamps the moment itself).
   */
  doneHiddenHereAt?: number;
  /**
   * Keep bought in place (ticket #147): a Shopping list's Done items stay in their Category
   * instead of moving to «Куплено», for both Members. Off (`false`, or absent on a row pulled
   * before it existed) unless a Member turns it on; only a Shopping list may have it on.
   */
  keepBoughtInPlace?: boolean;
  /**
   * The List icon's picture (ticket #212), a code of `LIST_ICON_PICTURES`; none (`null`, or absent
   * on a row pulled before it existed) shows the List kind's picture.
   */
  icon?: string | null;
  /** The List icon's colour, a code of `ICON_COLORS`; none shows the List kind's colour. */
  iconColor?: string | null;
}

/** What a Member writes: everything when creating, the changed fields afterwards. */
export interface ListDetails {
  name: string;
  kind: ListKind;
  visibility: Visibility;
  /** Only when creating a Child list: its Child. */
  childId?: string;
  /** Keep bought in place: only a Shopping list's, set in «Настройки списка». */
  keepBoughtInPlace?: boolean;
  /** The List icon, chosen in the new List sheet or «Настройки списка» («Иконка»). */
  icon?: string;
  iconColor?: string;
}

/** How often a todo item recurs (GLOSSARY: Repeat). */
export type Repeat = 'DAILY' | 'WEEKLY' | 'MONTHLY' | 'YEARLY';

/** An Item as the local store keeps it (the fields the sync pull sends). */
export interface Item {
  id: string;
  listId: string;
  text: string;
  /** The Item's Category in a Shopping list; none (`null` or absent) is the Unnamed category. */
  categoryId?: string | null;
  /** The Description: details or a link, several lines; `null` when there is none. */
  description: string | null;
  /**
   * A todo item's Due date: the day (`YYYY-MM-DD`) and, only with a day, a time of day (`HH:MM`),
   * both as written on the wall clock; none is `null` or absent.
   */
  dueDate?: string | null;
  dueTime?: string | null;
  /** A todo item's Repeat, only with a Due date; none is `null` or absent. */
  repeat?: Repeat | null;
  /**
   * A todo item's Assignee: the Member responsible, on a Shared list only; nobody is `null` or
   * absent.
   */
  assigneeId?: string | null;
  /** Done, and who marked it Done and when (set by the server when Done changes). */
  done: boolean;
  doneById?: string | null;
  doneAt?: string | null;
  /**
   * When this device ticked it off (ms), kept only until the server's copy with its done at
   * arrives; never sent (the server sets done at itself).
   */
  doneHereAt?: number;
  /**
   * When this device last gave it its name or its Category, or opened it again (ms), kept only until
   * the server's copy arrives; never sent (the server keeps the Category in the Item history).
   */
  placedHereAt?: number;
  /**
   * On a Shopping list, whether somebody asked for it by its name (#256); `false`: it is there only
   * for Recipes (`item_recipe`). Absent, like `true`, on one added here by hand and not pulled yet.
   */
  typed?: boolean;
  /** The Creator's Member id. Set by the server: absent until the pull after adding the Item. */
  creatorId?: string;
  /** ISO-8601. Set by the server: absent until the pull after adding the Item. */
  createdAt?: string;
}

/** A Category of a Shopping list as the local store keeps it (the fields the sync pull sends). */
export interface Category {
  id: string;
  listId: string;
  name: string;
  /** The ordering key: by position, ties by id; the Unnamed category's is the List's. */
  position: number;
}

/**
 * One name of a Shopping list's Item history as the local store keeps it (the fields the sync
 * pull sends): its latest spelling, the Category it last had and when it was last used. Written by
 * the server only.
 */
export interface ItemHistoryName {
  id: string;
  listId: string;
  name: string;
  /** `null`: the Unnamed category; absent on a row pulled before it was kept (#255). */
  categoryId?: string | null;
  /** ISO-8601. */
  lastUsedAt: string;
}

export const LIST_KINDS: readonly ListKind[] = ['SHOPPING', 'TODO', 'WISH'];

/** The kinds a Child list may have: a Child has no Shopping lists. */
export const CHILD_LIST_KINDS: readonly ListKind[] = ['TODO', 'WISH'];

/** Whether a List of this kind has a Visibility to choose: a Wish list is always Shared. */
export function hasVisibility(kind: ListKind): boolean {
  return kind !== 'WISH';
}

/** The «Личный» / «Общий» segments, wherever a List's Visibility is chosen. */
export const VISIBILITY_CHOICES: readonly { value: Visibility; label: ParseKeys }[] = [
  { value: 'PRIVATE', label: 'lists.visibility.private' },
  { value: 'SHARED', label: 'lists.visibility.shared' },
];

/** The texts that depend on a List's kind. */
export const KIND_TEXTS: Record<
  ListKind,
  {
    /** The kind's segment in «Вид». */
    choice: ParseKeys;
    /** The kind as a row's subtitle on the Child page. */
    name: ParseKeys;
    /** The «Новый …» sheet, and the «+» on «Списки» that opens it. */
    newTitle: ParseKeys;
    /** The List screen while the List has no Items. */
    noItems: ParseKeys;
    /** The header of the List screen's Items. */
    items: ParseKeys;
    /** One Item of the kind: the Item screen's title. */
    item: ParseKeys;
    /** The Item screen without its Item. */
    itemNotFound: ParseKeys;
    /**
     * Who marked an Item Done and when, with the kind's Done verb («Купила {{name}}, {{day}}»);
     * takes the Member's Grammatical gender as `context`.
     */
    doneBy: 'lists.doneBy.shopping' | 'lists.doneBy.todo' | 'lists.doneBy.wish';
    /** An Item's text field, «Товар «{{text}}»». */
    itemText: ParseKeys;
    /** The last row, which adds an Item. */
    newItem: ParseKeys;
    /** The kind's Done label, heading the Done Items. */
    done: ParseKeys;
    /** An Item's Done toggle, «Куплено «{{text}}»». */
    doneToggle: ParseKeys;
    /** The footer under «Без уведомлений» in «Настройки списка», naming the kind's Items. */
    muteAbout: ParseKeys;
  }
> = {
  SHOPPING: {
    choice: 'lists.kind.shopping',
    name: 'lists.kindName.shopping',
    newTitle: 'lists.newKind.shopping',
    noItems: 'lists.noItems.shopping',
    items: 'lists.items.shopping',
    item: 'lists.item.shopping',
    itemNotFound: 'lists.itemNotFound.shopping',
    doneBy: 'lists.doneBy.shopping',
    itemText: 'lists.itemText.shopping',
    newItem: 'lists.newItem.shopping',
    done: 'lists.done.shopping',
    doneToggle: 'lists.doneToggle.shopping',
    muteAbout: 'lists.mute.about.shopping',
  },
  TODO: {
    choice: 'lists.kind.todo',
    name: 'lists.kindName.todo',
    newTitle: 'lists.newKind.todo',
    noItems: 'lists.noItems.todo',
    items: 'lists.items.todo',
    item: 'lists.item.todo',
    itemNotFound: 'lists.itemNotFound.todo',
    doneBy: 'lists.doneBy.todo',
    itemText: 'lists.itemText.todo',
    newItem: 'lists.newItem.todo',
    done: 'lists.done.todo',
    doneToggle: 'lists.doneToggle.todo',
    muteAbout: 'lists.mute.about.todo',
  },
  WISH: {
    choice: 'lists.kind.wish',
    name: 'lists.kindName.wish',
    newTitle: 'lists.newKind.wish',
    noItems: 'lists.noItems.wish',
    items: 'lists.items.wish',
    item: 'lists.item.wish',
    itemNotFound: 'lists.itemNotFound.wish',
    doneBy: 'lists.doneBy.wish',
    itemText: 'lists.itemText.wish',
    newItem: 'lists.newItem.wish',
    done: 'lists.done.wish',
    doneToggle: 'lists.doneToggle.wish',
    muteAbout: 'lists.mute.about.wish',
  },
};
